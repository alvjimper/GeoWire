# GeoWire

App Android personal y no comercial para un Pixel 10 Pro. Muestra en un mapamundi dónde hay tensión geopolítica y por qué, con la fuente y la fecha de cada dato.

El móvil pide los datos directamente a cada fuente. No hay servidor, cuentas, claves, analítica ni ubicación. Después de instalarla, no hace falta el PC.

## Descargar e instalar

Necesitas un móvil con Android 16 o superior y un PC con JDK 21 y el SDK de Android 37.1.

1. Descarga el proyecto con **Code > Download ZIP** y descomprímelo, o clónalo:

       git clone https://github.com/alvjimper/GeoWire.git

2. En el móvil: **Ajustes > Información del teléfono**, pulsa siete veces **Número de compilación**. Después, en **Sistema > Opciones para desarrolladores**, activa **Depuración USB**.
3. Conecta el móvil por USB y acepta el aviso.
4. Abre la carpeta en Android Studio y pulsa **Run**. Sin Android Studio: `./gradlew :app:installDebug`.

### Con tu propia firma, en Windows

El script busca el JDK en `%USERPROFILE%\Android\jdk` y el SDK en `%USERPROFILE%\Android\Sdk`. En PowerShell, desde la carpeta del proyecto:

    powershell -ExecutionPolicy Bypass -File herramientas\firmar.ps1 -Instalar

La primera vez crea tu clave de firma y te pide una contraseña. El APK queda en `entrega\geowire.apk`; también puedes copiarlo al móvil y abrirlo allí.

Si el móvil tiene una versión de pruebas, Android rechaza el cambio de firma. Desinstálala una vez y repite. Los datos se vuelven a descargar.

## Guardar la clave de firma

Está en `C:\Users\<tu usuario>\Claves\radar-tensiones.jks`, fuera del proyecto.

- Guarda una copia del archivo fuera del PC y la contraseña en tu gestor de contraseñas.
- No la subas a ningún repositorio. `.gitignore` excluye los archivos `.jks` y `.keystore`.
- Si la pierdes, la app instalada sigue funcionando. Para actualizarla tendrás que desinstalarla y crear otra clave.

## Actualizar los datos

Se actualizan solos una vez al día, con batería suficiente. Los conflictos, la prensa y las personas sancionadas esperan al Wi-Fi, porque ocupan más. Para hacerlo a mano: toca **Fuentes y método** y después **Buscar datos nuevos**.

Los titulares se piden cada hora, con cualquier red y batería suficiente, y al abrir la app si han pasado 15 minutos. Con el móvil quieto, Android puede retrasarlos.

Los datos nuevos sustituyen a los antiguos y ningún titular dura más de dos días, así que la app no crece con el uso.

## Actualizar la app

Cambia el código, sube `versionCode` en `app/build.gradle.kts` y vuelve a instalarla con la misma clave.

Hay algo que solo cambia así: la tabla de **sanciones de la UE y la ONU**. Se revisa a mano en `app/src/main/assets/datos/regimenes.json`. Cuando vence el plazo de un régimen, la app lo marca como pendiente de confirmar hasta que instales una versión revisada.

## Si una fuente deja de funcionar

La app conserva el último dato válido y lo avisa arriba y en **Fuentes y método**. Si dura semanas, la fuente habrá cambiado de formato y hay que corregir su objeto en `datos/Fuentes.kt` o `datos/Ucdp.kt`.

## Añadir una fuente

1. Lee sus condiciones de uso y haz una petición real.
2. En `datos/Fuentes.kt`, crea un objeto que descargue, valide y devuelva filas. Si la respuesta no es de fiar, lanza `Anomalia`.
3. En `datos/Base.kt`, añade su tabla y sube la versión de la base.
4. En `datos/Sincronizador.kt`, añádela a `Fuente`, con cada cuántos días se pide y cuándo se considera atrasada, y a `ejecutar`, que la guarda en una transacción.
5. En `metodo/Metodo.kt`, añade su nombre, su licencia y su enlace.
6. Añade tests en `FuentesTest` y `SincronizadorTest`.

### Añadir un medio

Lee sus condiciones y comprueba que permiten el uso personal. Después añade una línea a `Canal`, en `datos/Noticias.kt`, con la dirección de su RSS.

## Colaborar

Puedes usar, copiar y modificar el código. Para proponer un cambio, haz un fork y abre un pull request.

1. Necesitas JDK 21 o superior y el SDK de Android 37.1. Con Android Studio basta: abre la carpeta y él crea `local.properties`.
2. Compila con `./gradlew :app:assembleDebug` y pasa los tests con `./gradlew :app:testDebugUnitTest`. No hace falta ninguna clave ni cuenta.
3. No inventes datos: sin dato válido se enseña el último con su fecha, o «sin datos». Los territorios siguen las resoluciones de la ONU.

No subas claves, contraseñas, capturas de tu móvil ni rutas con tu nombre de usuario.

## Licencias

**Código:** MIT, en `LICENSE`. No cubre los datos, las tipografías ni los titulares, que conservan sus propias condiciones.

**Tipografías:** Archivo y Newsreader, SIL Open Font License, en `app/src/main/assets/licencias`.

**Datos:** UCDP, CC BY 4.0. OpenSanctions, CC BY-NC 4.0. Banco Mundial, CC BY 4.0. Wikipedia, CC BY-SA 4.0. Wikidata, CC0. Natural Earth, dominio público. GDELT e IMF PortWatch, uso libre citando la fuente. Los titulares pertenecen a cada medio y solo se enseñan con enlace al original, para uso personal; Global Voices, CC BY. **OpenSanctions impide el uso comercial.**
