package es.radartensiones.datos

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.withWriteTransaction
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

// Las fechas son días desde 1970 (`LocalDate.toEpochDay`) y los meses, AAAAMM.

@Serializable
@Entity
class Evento(
    @PrimaryKey val id: Int, val lat: Double, val lon: Double, val mejor: Int, val baja: Int, val alta: Int,
    val inicio: Int, val fin: Int, val precision: Int, val paisGw: Int, val tipo: Int, val conflicto: Int, val bandoA: String, val bandoB: String,
) {
    fun aUcdp() = EventoUcdp(lat, lon, mejor, baja, alta, fecha(inicio), fecha(fin), precision, paisGw, tipo, conflicto, bandoA, bandoB)
}

/** Muertes de un país en un mes. Si falta la fila y UCDP cubre el país, son cero. */
@Serializable
@Entity(primaryKeys = ["paisGw", "mes"])
class MesUcdp(val paisGw: Int, val mes: Int, val mejor: Int, val baja: Int, val alta: Int)

/** Eventos que GDELT detecta en prensa sobre un país en un día. [conflicto]: solo conflicto material. */
@Serializable
@Entity(primaryKeys = ["dia", "iso"])
class PrensaDia(val dia: Int, val iso: String, val total: Int, val conflicto: Int)

/** Personas y entidades sancionadas *vinculadas* a un país. No significa que el país esté sancionado. */
@Serializable
@Entity
class Sancionados(@PrimaryKey val iso: String, val personas: Int, val entidades: Int, val otros: Int)

/** [certeza]: `dia`, `mes`, `anio` o `dudosa` si Wikidata da varias fechas. */
@Serializable
@Entity
class Eleccion(@PrimaryKey val id: String, val iso: String, val tipo: String, val fecha: Int, val certeza: String, val otrasFechas: String)

@Serializable
@Entity(primaryKeys = ["paso", "dia"])
class PasoDia(val paso: String, val dia: Int, val total: Int, val petroleros: Int, val contenedores: Int, val graneleros: Int, val otros: Int)

@Serializable
@Entity(primaryKeys = ["iso", "clave"])
class Indicador(val iso: String, val clave: String, val anio: Int, val valor: Double)

@Serializable
@Entity
class PaisTexto(@PrimaryKey val iso: String, val capital: String, val gobierno: String, val articulo: String)

@Entity
class Resumen(@PrimaryKey val iso: String, val texto: String, val url: String, val descargado: Long)

@Entity(primaryKeys = ["iso", "url"])
class Titular(val iso: String, val url: String, val titulo: String, val medio: String, val idioma: String, val dia: Int)

/** Países abiertos hace poco. Fuera de los últimos 20 se borran sus textos y titulares. */
@Entity
class Abierto(@PrimaryKey val iso: String, val momento: Long, val titulares: Long)

/** Un titular reciente. [paises] va entre comas, ",SDN,TCD,". Los votos solo existen en la comunidad. */
@Entity(primaryKeys = ["canal", "url"])
data class Noticia(
    val url: String, val canal: String, val titulo: String, val momento: Long, val paises: String, val votos: Int = 0, val comentarios: Int = 0,
)

/** [etag] identifica la última respuesta: si no ha cambiado, el servidor contesta sin contenido. */
@Entity
data class EstadoCanal(@PrimaryKey val canal: String, val intento: Long, val exito: Long, val etag: String = "", val fallos: Int = 0)

/** [intento] y [exito] en milisegundos. [version] guarda lo ya procesado, si la fuente lo necesita. */
@Serializable
@Entity
data class Estado(
    @PrimaryKey val fuente: String, val intento: Long, val exito: Long, val hasta: Int, val version: String = "",
    val fallos: Int = 0, val error: String = "", val aviso: String = "",
)

@Dao
abstract class Datos {
    @Query("SELECT * FROM Evento ORDER BY id") abstract suspend fun eventos(): List<Evento>
    @Query("SELECT * FROM MesUcdp") abstract suspend fun serie(): List<MesUcdp>
    @Query("SELECT * FROM PrensaDia") abstract suspend fun prensa(): List<PrensaDia>
    @Query("SELECT DISTINCT dia FROM PrensaDia") abstract suspend fun diasPrensa(): List<Int>
    @Query("SELECT * FROM Sancionados") abstract suspend fun sancionados(): List<Sancionados>
    @Query("SELECT * FROM Eleccion ORDER BY fecha") abstract suspend fun elecciones(): List<Eleccion>
    @Query("SELECT * FROM PasoDia") abstract suspend fun pasos(): List<PasoDia>
    @Query("SELECT * FROM Indicador") abstract suspend fun indicadores(): List<Indicador>
    @Query("SELECT * FROM PaisTexto") abstract suspend fun textos(): List<PaisTexto>
    @Query("SELECT * FROM PaisTexto WHERE iso = :iso") abstract suspend fun texto(iso: String): PaisTexto?
    @Query("SELECT * FROM Resumen WHERE iso = :iso") abstract suspend fun resumen(iso: String): Resumen?
    @Query("SELECT * FROM Titular WHERE iso = :iso ORDER BY dia DESC") abstract suspend fun titulares(iso: String): List<Titular>
    @Query("SELECT * FROM Resumen WHERE iso = :iso") abstract fun observarResumen(iso: String): Flow<Resumen?>
    @Query("SELECT * FROM Titular WHERE iso = :iso ORDER BY dia DESC") abstract fun observarTitulares(iso: String): Flow<List<Titular>>
    @Query("SELECT * FROM Abierto WHERE iso = :iso") abstract suspend fun abierto(iso: String): Abierto?
    @Query("SELECT COUNT(DISTINCT iso) FROM Titular") abstract suspend fun paisesConTitulares(): Int
    @Query("SELECT * FROM Estado") abstract suspend fun estados(): List<Estado>
    @Query("SELECT * FROM Estado") abstract fun observar(): Flow<List<Estado>>

    @Query("SELECT * FROM Noticia ORDER BY momento DESC") abstract fun observarNoticias(): Flow<List<Noticia>>
    @Query("SELECT * FROM Noticia ORDER BY momento DESC") abstract suspend fun noticias(): List<Noticia>
    @Query("SELECT * FROM EstadoCanal") abstract fun observarCanales(): Flow<List<EstadoCanal>>
    @Query("SELECT * FROM EstadoCanal") abstract suspend fun canales(): List<EstadoCanal>

    @Insert abstract suspend fun ponerNoticias(x: List<Noticia>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponerCanal(x: EstadoCanal)
    @Query("DELETE FROM Noticia WHERE canal = :canal") abstract suspend fun quitarNoticias(canal: String)
    @Query("DELETE FROM Noticia WHERE momento < :desde") abstract suspend fun recortarNoticias(desde: Long)
    @Insert abstract suspend fun ponerEventos(x: List<Evento>)
    @Insert abstract suspend fun ponerSerie(x: List<MesUcdp>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponerPrensa(x: List<PrensaDia>)
    @Insert abstract suspend fun ponerSancionados(x: List<Sancionados>)
    @Insert abstract suspend fun ponerElecciones(x: List<Eleccion>)
    @Insert abstract suspend fun ponerPasos(x: List<PasoDia>)
    @Insert abstract suspend fun ponerIndicadores(x: List<Indicador>)
    @Insert abstract suspend fun ponerTextos(x: List<PaisTexto>)
    @Insert abstract suspend fun ponerTitulares(x: List<Titular>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponerResumen(x: Resumen)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponerAbierto(x: Abierto)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun ponerEstado(x: Estado)

    @Query("DELETE FROM Evento") abstract suspend fun quitarEventos()
    @Query("DELETE FROM MesUcdp") abstract suspend fun quitarSerie()
    @Query("DELETE FROM PrensaDia WHERE dia <= (SELECT MAX(dia) FROM PrensaDia) - :dias") abstract suspend fun recortarPrensa(dias: Int)
    @Query("DELETE FROM Sancionados") abstract suspend fun quitarSancionados()
    @Query("DELETE FROM Eleccion") abstract suspend fun quitarElecciones()
    @Query("DELETE FROM PasoDia") abstract suspend fun quitarPasos()
    @Query("DELETE FROM Indicador") abstract suspend fun quitarIndicadores()
    @Query("DELETE FROM PaisTexto") abstract suspend fun quitarTextos()
    @Query("DELETE FROM Titular WHERE iso = :iso") abstract suspend fun quitarTitulares(iso: String)
    @Query("DELETE FROM Abierto WHERE iso NOT IN (SELECT iso FROM Abierto ORDER BY momento DESC LIMIT :n)") abstract suspend fun recortarAbiertos(n: Int)
    @Query("DELETE FROM Titular WHERE iso NOT IN (SELECT iso FROM Abierto)") abstract suspend fun limpiarTitulares()
    @Query("DELETE FROM Resumen WHERE iso NOT IN (SELECT iso FROM Abierto)") abstract suspend fun limpiarResumenes()
}

@Database(
    entities = [
        Evento::class, MesUcdp::class, PrensaDia::class, Sancionados::class, Eleccion::class, PasoDia::class, Indicador::class,
        PaisTexto::class, Resumen::class, Titular::class, Abierto::class, Estado::class, Noticia::class, EstadoCanal::class,
    ],
    version = 4, // 2: Palestina, separada de Israel en los eventos. 3: noticias. 4: Sáhara Occidental, separado de Marruecos
    exportSchema = false,
)
abstract class Base : RoomDatabase() {
    abstract fun datos(): Datos

    /** Todo o nada: si algo falla a mitad, queda lo que había. */
    suspend fun transaccion(bloque: suspend Datos.() -> Unit) = withWriteTransaction { datos().bloque() }

    companion object {
        @Volatile private var unica: Base? = null

        fun de(contexto: Context): Base = unica ?: synchronized(this) {
            unica ?: abrir(contexto.applicationContext, "radar.db").also { unica = it }
        }

        /** Todo se puede volver a descargar: ante un cambio de esquema se empieza por la copia inicial. */
        fun abrir(contexto: Context, nombre: String): Base = Room.databaseBuilder<Base>(contexto, nombre)
            .setDriver(AndroidSQLiteDriver()).fallbackToDestructiveMigration(true).build()
    }
}
