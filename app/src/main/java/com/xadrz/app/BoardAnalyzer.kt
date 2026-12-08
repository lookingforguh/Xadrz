package com.xadrz.app

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log

/**
 * Analisa uma imagem do tabuleiro de xadrez e converte para FEN.
 *
 * Estratégia:
 * 1. Detectar os limites do tabuleiro na screenshot
 * 2. Dividir em 64 casas (8x8)
 * 3. Classificar cada casa (vazia ou qual peça)
 * 4. Montar a string FEN
 */
class BoardAnalyzer {

    companion object {
        const val TAG = "XadrzBoard"
    }

    data class BoardRegion(
        val x: Int,
        val y: Int,
        val size: Int
    )

    data class AnalysisResult(
        val fen: String,
        val boardRegion: BoardRegion,
        val isWhiteBottom: Boolean
    )

    /**
     * Detecta o tabuleiro na screenshot procurando por um padrão
     * quadriculado de cores alternantes.
     */
    fun findBoard(screenshot: Bitmap): BoardRegion? {
        val w = screenshot.width
        val h = screenshot.height

        // Procurar uma região quadrada com padrão xadrez
        // Estratégia: varrer linhas horizontais procurando transições de cor regulares
        // O tabuleiro do Chess.com usa cores como:
        // Casa clara: ~#EBECD0 ou ~#F0D9B5
        // Casa escura: ~#779556 ou ~#B58863

        var bestX = 0
        var bestY = 0
        var bestSize = 0

        // Varrer de cima para baixo procurando o início do tabuleiro
        val sampleStep = 4
        for (y in 0 until h - 100 step sampleStep) {
            for (x in 0 until w - 100 step sampleStep) {
                val pixel = screenshot.getPixel(x, y)
                if (isBoardColor(pixel)) {
                    // Encontrou possível borda do tabuleiro
                    val size = measureBoardSize(screenshot, x, y)
                    if (size > bestSize && size >= 200) {
                        bestX = x
                        bestY = y
                        bestSize = size
                    }
                }
            }
        }

        if (bestSize < 200) {
            Log.w(TAG, "Tabuleiro não encontrado")
            return null
        }

        Log.d(TAG, "Tabuleiro encontrado: ($bestX, $bestY) tamanho=$bestSize")
        return BoardRegion(bestX, bestY, bestSize)
    }

    /**
     * Mede o tamanho do tabuleiro a partir de um ponto candidato.
     */
    private fun measureBoardSize(bmp: Bitmap, startX: Int, startY: Int): Int {
        val w = bmp.width
        val h = bmp.height

        // Verificar quantos pixels para a direita continuam sendo "cor de tabuleiro"
        var endX = startX
        for (x in startX until minOf(w, startX + 800)) {
            val pixel = bmp.getPixel(x, startY)
            if (isBoardColor(pixel)) {
                endX = x
            } else if (x - endX > 10) {
                break
            }
        }

        var endY = startY
        for (y in startY until minOf(h, startY + 800)) {
            val pixel = bmp.getPixel(startX, y)
            if (isBoardColor(pixel)) {
                endY = y
            } else if (y - endY > 10) {
                break
            }
        }

        val sizeX = endX - startX
        val sizeY = endY - startY

        // O tabuleiro deve ser aproximadamente quadrado
        return if (Math.abs(sizeX - sizeY) < sizeX * 0.15) {
            minOf(sizeX, sizeY)
        } else {
            0
        }
    }

    /**
     * Verifica se um pixel tem cor compatível com casa de tabuleiro.
     * Cobre os temas mais comuns do Chess.com.
     */
    private fun isBoardColor(pixel: Int): Boolean {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)

        // Casa clara (vários temas)
        if (r in 200..255 && g in 200..255 && b in 160..230) return true
        // Casa escura verde (tema padrão Chess.com)
        if (r in 100..140 && g in 140..170 && b in 60..110) return true
        // Casa escura marrom
        if (r in 160..200 && g in 120..150 && b in 80..120) return true
        // Casa clara bege
        if (r in 230..250 && g in 220..245 && b in 190..220) return true

        return false
    }

    /**
     * Analisa o tabuleiro e gera a posição FEN.
     * Usa análise de cor dos pixels para classificar as peças.
     */
    fun analyze(screenshot: Bitmap, region: BoardRegion): AnalysisResult {
        val sqSize = region.size / 8
        val board = Array(8) { Array(8) { "" } }

        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val sqX = region.x + col * sqSize
                val sqY = region.y + row * sqSize
                board[row][col] = classifySquare(screenshot, sqX, sqY, sqSize, row, col)
            }
        }

        // Detectar se brancas estão embaixo
        // No Chess.com, se as brancas estão embaixo, os peões brancos estarão nas linhas 6-7
        val isWhiteBottom = detectOrientation(board)

        val fen = boardToFen(board)
        // Se pretas estão embaixo, o FEN precisa ser invertido
        val finalFen = if (isWhiteBottom) fen else flipFen(fen)

        Log.d(TAG, "FEN: $finalFen (brancas embaixo: $isWhiteBottom)")
        return AnalysisResult("$finalFen w - - 0 1", region, isWhiteBottom)
    }

    /**
     * Classifica o conteúdo de uma casa analisando os pixels.
     * Retorna: "", "P", "N", "B", "R", "Q", "K", "p", "n", "b", "r", "q", "k"
     */
    private fun classifySquare(
        bmp: Bitmap, x: Int, y: Int, size: Int, row: Int, col: Int
    ): String {
        // Área central da casa (evitar bordas)
        val margin = size / 5
        val cx = x + margin
        val cy = y + margin
        val inner = size - 2 * margin

        if (inner <= 0) return ""

        var darkPixels = 0
        var lightPixels = 0
        var totalPixels = 0
        var totalR = 0L
        var totalG = 0L
        var totalB = 0L

        // Amostrar pixels da área central
        val step = maxOf(1, inner / 10)
        for (py in cy until minOf(bmp.height, cy + inner) step step) {
            for (px in cx until minOf(bmp.width, cx + inner) step step) {
                val pixel = bmp.getPixel(px, py)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)

                totalR += r
                totalG += g
                totalB += b
                totalPixels++

                val lum = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                if (lum < 80) darkPixels++
                else if (lum > 200) lightPixels++
            }
        }

        if (totalPixels == 0) return ""

        val avgR = (totalR / totalPixels).toInt()
        val avgG = (totalG / totalPixels).toInt()
        val avgB = (totalB / totalPixels).toInt()

        // Determinar se a casa está vazia comparando com cor esperada da casa
        val isLightSquare = (row + col) % 2 == 0
        val diffFromBoard = calculateBoardColorDiff(avgR, avgG, avgB, isLightSquare)

        if (diffFromBoard < 25) {
            return "" // Casa vazia
        }

        // Tem peça — determinar cor (branca ou preta)
        val darkRatio = darkPixels.toFloat() / totalPixels
        val lightRatio = lightPixels.toFloat() / totalPixels

        val isWhitePiece = lightRatio > darkRatio

        // Classificação simplificada baseada na forma/tamanho da peça
        // Para uma versão mais robusta, usar ML ou template matching
        val pieceChar = estimatePieceType(bmp, x, y, size, isWhitePiece)

        return pieceChar
    }

    private fun calculateBoardColorDiff(r: Int, g: Int, b: Int, lightSquare: Boolean): Int {
        return if (lightSquare) {
            // Casa clara
            val dr = Math.abs(r - 235)
            val dg = Math.abs(g - 235)
            val db = Math.abs(b - 200)
            (dr + dg + db) / 3
        } else {
            // Casa escura
            val dr = Math.abs(r - 120)
            val dg = Math.abs(g - 150)
            val db = Math.abs(b - 85)
            (dr + dg + db) / 3
        }
    }

    /**
     * Estima o tipo de peça pela análise de forma.
     * Versão simplificada — conta a distribuição de pixels da peça.
     */
    private fun estimatePieceType(
        bmp: Bitmap, x: Int, y: Int, size: Int, isWhite: Boolean
    ): String {
        // Análise da silhueta vertical
        val margin = size / 6
        val inner = size - 2 * margin

        // Contar pixels da peça em faixas horizontais
        var topPixels = 0
        var midPixels = 0
        var botPixels = 0
        var totalPiecePixels = 0

        val third = inner / 3
        val step = maxOf(1, inner / 12)

        for (py in (y + margin) until minOf(bmp.height, y + size - margin) step step) {
            for (px in (x + margin) until minOf(bmp.width, x + size - margin) step step) {
                val pixel = bmp.getPixel(px, py)
                val lum = (0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)).toInt()
                val isPiecePixel = if (isWhite) lum > 180 else lum < 60

                if (isPiecePixel) {
                    totalPiecePixels++
                    val relY = py - (y + margin)
                    when {
                        relY < third -> topPixels++
                        relY < 2 * third -> midPixels++
                        else -> botPixels++
                    }
                }
            }
        }

        if (totalPiecePixels < 5) return if (isWhite) "P" else "p"

        val topRatio = topPixels.toFloat() / totalPiecePixels
        val midRatio = midPixels.toFloat() / totalPiecePixels
        val botRatio = botPixels.toFloat() / totalPiecePixels
        val fillRatio = totalPiecePixels.toFloat() / ((inner / step) * (inner / step))

        // Heurísticas de forma (simplificadas)
        val type = when {
            fillRatio > 0.6 -> "R"   // Torre — bloco compacto
            topRatio > 0.4 -> "K"    // Rei — coroa no topo
            topRatio > 0.35 && midRatio < 0.25 -> "B" // Bispo — ponta fina
            botRatio > 0.5 -> "P"    // Peão — base larga, topo fino
            midRatio > 0.4 -> "Q"    // Rainha — distribuição mais uniforme
            topRatio < 0.2 && midRatio > 0.3 -> "N" // Cavalo
            else -> "P"
        }

        return if (isWhite) type else type.lowercase()
    }

    private fun detectOrientation(board: Array<Array<String>>): Boolean {
        // Contar peças brancas na metade inferior vs superior
        var bottomWhite = 0
        var topWhite = 0
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val piece = board[row][col]
                if (piece.isNotEmpty()) {
                    if (piece[0].isUpperCase()) {
                        if (row >= 4) bottomWhite++ else topWhite++
                    }
                }
            }
        }
        return bottomWhite >= topWhite
    }

    private fun boardToFen(board: Array<Array<String>>): String {
        val rows = mutableListOf<String>()
        for (row in 0 until 8) {
            var empty = 0
            val sb = StringBuilder()
            for (col in 0 until 8) {
                val p = board[row][col]
                if (p.isEmpty()) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(p)
                }
            }
            if (empty > 0) sb.append(empty)
            rows.add(sb.toString())
        }
        return rows.joinToString("/")
    }

    private fun flipFen(fen: String): String {
        val rows = fen.split("/")
        return rows.reversed().joinToString("/") { row ->
            row.map { ch ->
                if (ch.isLetter()) {
                    if (ch.isUpperCase()) ch.lowercaseChar() else ch.uppercaseChar()
                } else ch
            }.joinToString("")
        }
    }
}
