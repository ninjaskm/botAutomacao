package com.matheus.bot

// Visao de minigame pura (sem Bitmap, sem OCR, sem ML Kit): so recebe
// palavras ja lidas e pixels ja recortados, entao roda no teste
// unitario normal. ScreenCaptureAnalyzer.detectMiniGame delega para
// ca; a logica que roda no jogo e a mesma que o teste cobre.
// Medidas em bot-visao-calibracao (README): areas desenhadas pelo
// usuario nas fotos e medidas por cor, nao no olho.
object MiniGameVision {

    // Area de leitura do minigame: retangulo vermelho da foto 1
    // (print de combate anotado). Antes o OCR valia qualquer palavra
    // com centerY em 0.10-0.82 na largura toda; agora so vale palavra
    // com o centro DENTRO deste retangulo. Efeito colateral bom: as
    // caixas de overlay do bot (topo esq/dir) ficam fora da area.
    val MINIGAME_AREA = NormRect(left = 0.370f, top = 0.168f, right = 0.841f, bottom = 0.773f)

    // Area do arremesso (ping-pong): retangulo vermelho da foto 2.
    // Os pontos de prova da barra (topo 0.572-0.598, lados 0.569-0.601)
    // e os dots (0.585, 0.655) e (0.585, 0.580) ja estao dentro dela,
    // entao nada muda neles — a area so documenta onde o funil fica.
    // O texto "TOQUE PARA ARREMESSAR!" NAO esta dentro desta area
    // (o centro dele e 0.73, 0.22, fora a direita): o OCR continua
    // sendo lido na MINIGAME_AREA, nao nesta.
    val PINGPONG_AREA = NormRect(left = 0.523f, top = 0.161f, right = 0.645f, bottom = 0.778f)

    // Areas da seta: contorno vermelho da foto 3, em 3 sub-caixas
    // (cima, meio, baixo). A seta da foto 3 esta na do meio, apontando
    // para a direita. Seta para cima/baixo ainda nao tem frame real.
    val ARROW_AREAS = listOf(
        NormRect(left = 0.50f, top = 0.10f, right = 0.63f, bottom = 0.35f),
        NormRect(left = 0.38f, top = 0.35f, right = 0.78f, bottom = 0.65f),
        NormRect(left = 0.52f, top = 0.65f, right = 0.62f, bottom = 0.85f)
    )

    // Alvo do arremesso: linha verde medida na foto 2 (centro do
    // traco verde: 0.583, 0.500). Antigo era (0.585, 0.50) — o pedido
    // "um pouquinho para a esquerda" mediu 0.002 (2 px no frame).
    val PINGPONG_TARGET = NormPoint(0.583f, 0.500f)

    // Piso de pixels lavanda para dizer que a seta esta na area.
    // Medido: foto 3 tem 6.6% na sub-caixa do meio; combate 0.0% e
    // arremesso 0.6% no maximo. Margem de ~5x para os dois lados.
    const val LAVANDA_PISO = 0.03f

    val ARROW_KEYS = listOf("PASSE O DEDO", "DEDO RAPIDO", "PASSE")
    val PINGPONG_KEYS = listOf("ARREMESSAR", "PARA ARREMESSAR")
    val BAR_KEYS = listOf("TOQUE RAPIDO", "TOQUE RAPID", "T0QUE RAPID", "TOQUE")

    // Palavra-chave com o centro dentro da MINIGAME_AREA. Antes so o
    // centerY era filtrado (0.10-0.82); agora o X tambem vale.
    fun hasKeyword(words: List<OcrWord>, keys: List<String>): Boolean {
        val targets = keys.map { OcrWord.normalizeText(it) }
        return words.any { w ->
            w.bounds.centerX in MINIGAME_AREA.left..MINIGAME_AREA.right &&
                w.bounds.centerY in MINIGAME_AREA.top..MINIGAME_AREA.bottom &&
                targets.any { t -> w.normalized.contains(t) }
        }
    }

    // Pixel lavanda: a seta do minigame e lavanda clara. O teste
    // rejeita amarelo (Flash), cinza (inimigo prateado) e branco
    // (texto de dano): todos tem b-r pequeno ou b baixo.
    fun isLavenderPixel(r: Int, g: Int, b: Int): Boolean {
        return b > 200 && (b - r) > 40 && (b - g) > 30
    }

    // Fracao de pixels lavanda dentro de UMA sub-caixa ja recortada
    // (amostra 1 em cada 4 px nos dois eixos, igual ao simulador).
    // Recebe so a caixa para nao alocar o frame inteiro a toa.
    fun lavenderFractionInBox(boxPixels: IntArray, boxW: Int, boxH: Int): Float {
        var hits = 0
        var total = 0
        var y = 0
        while (y < boxH) {
            var x = 0
            while (x < boxW) {
                val c = boxPixels[y * boxW + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (isLavenderPixel(r, g, b)) hits++
                total++
                x += 4
            }
            y += 4
        }
        return if (total == 0) 0f else hits.toFloat() / total.toFloat()
    }

    // Seta presente se a caixa tiver lavanda acima do piso.
    fun hasArrowLavenderInBox(boxPixels: IntArray, boxW: Int, boxH: Int): Boolean {
        return lavenderFractionInBox(boxPixels, boxW, boxH) > LAVANDA_PISO
    }
}
