package es.radartensiones.calculo

/** Todo lo ajustable del índice de tensión está aquí. Cambiar algo obliga a revisar los 25 primeros (`IndiceTest`). */
object ConfigIndice {
    const val PESO_VIOLENCIA = 50
    const val PESO_CAMBIO = 20
    const val PESO_PRENSA = 20
    const val PESO_SANCIONES = 10

    /** Muertes en 90 días que dan la violencia máxima. En escala logarítmica, 100 muertes son la mitad. */
    const val MUERTES_MAXIMO = 10_000.0

    /** Por debajo de estas muertes, pasar de 1 a 3 no es un empeoramiento. */
    const val CAMBIO_MINIMO = 25.0
    /** Se suma a ambos periodos para que las cifras pequeñas no disparen la proporción. */
    const val CAMBIO_COLCHON = 10.0
    /** Veces que tienen que multiplicarse las muertes para llegar al máximo. */
    const val CAMBIO_MAXIMO = 4.0

    /** Días recientes de prensa que se comparan con los 28 de la ventana. */
    const val PRENSA_DIAS = 7
    /** Eventos en 28 días para que la proporción de un país signifique algo. */
    const val PRENSA_MINIMO = 500
    /** Aumento sobre lo habitual que da el máximo: 1 es el doble. */
    const val PRENSA_MAXIMO = 1.0

    val TRAMOS = listOf(0 to "calma", 20 to "vigilancia", 40 to "tensión", 60 to "alta", 80 to "crisis")
}
