package app.chua.core

/** Imagem YUV com os três planos na mesma resolução. O lado maior costuma ter 640 px. */
class Frame(val w: Int, val h: Int, val y: ByteArray, val u: ByteArray, val v: ByteArray, val tMs: Long)

/** Aro marcado na imagem: centro da boca e largura, em pixels do [Frame]. */
data class Hoop(val cx: Float, val cy: Float, val w: Float)

/** Objeto em movimento com tamanho compatível com o da bola. */
data class Blob(val x: Float, val y: Float, val size: Float, val area: Int, val u: Float, val v: Float, val tMs: Long) {
    /** 0 = nada laranja, 1 = bem laranja. */
    val orange: Float get() = (((v - 128f) - (u - 128f)) / 45f).coerceIn(0f, 1f)
}

data class ArcPoint(val x: Float, val y: Float, val tMs: Long)
