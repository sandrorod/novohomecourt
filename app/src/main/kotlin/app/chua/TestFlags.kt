package app.chua

/** Só a versão de teste muda isto: grava com cortes também a partir de um vídeo da galeria. */
object TestFlags { /** Sem animação: computador de teste lento. */ @Volatile var calm = false; @Volatile var cut = false; @Volatile var rec = false }
