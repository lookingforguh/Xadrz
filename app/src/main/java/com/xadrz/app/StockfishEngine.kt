package com.xadrz.app

import android.util.Log
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Wrapper para o Stockfish engine rodando como processo nativo.
 *
 * NOTA: Para funcionar, é necessário compilar o Stockfish para ARM
 * e incluir o binário em assets/ ou jniLibs/.
 * Alternativa: usar uma lib Java de xadrez (ex: stockfish-android).
 *
 * Por enquanto, implementa uma análise simples de posição
 * que pode ser substituída pelo Stockfish real depois.
 */
class StockfishEngine {

    companion object {
        const val TAG = "XadrzEngine"
    }

    data class BestMove(
        val from: String,     // ex: "e2"
        val to: String,       // ex: "e4"
        val eval: Int,        // centipawns
        val uciMove: String   // ex: "e2e4"
    )

    private var process: Process? = null
    private var reader: BufferedReader? = null
    private var writer: OutputStreamWriter? = null
    private var isReady = false

    /**
     * Inicializa o engine.
     * @param enginePath caminho para o binário do Stockfish
     */
    suspend fun init(enginePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val pb = ProcessBuilder(enginePath)
            pb.redirectErrorStream(true)
            process = pb.start()
            reader = BufferedReader(InputStreamReader(process!!.inputStream))
            writer = OutputStreamWriter(process!!.outputStream)

            sendCommand("uci")
            waitFor("uciok")
            sendCommand("isready")
            waitFor("readyok")
            isReady = true
            Log.d(TAG, "Stockfish iniciado")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Falha ao iniciar Stockfish", e)
            false
        }
    }

    /**
     * Busca o melhor lance para uma posição FEN.
     * @param fen posição em notação FEN
     * @param depth profundidade de busca
     * @return melhor lance encontrado
     */
    suspend fun getBestMove(fen: String, depth: Int = 14): BestMove? = withContext(Dispatchers.IO) {
        if (!isReady) {
            Log.w(TAG, "Engine não está pronto")
            return@withContext null
        }

        try {
            sendCommand("position fen $fen")
            sendCommand("go depth $depth")

            var bestMoveStr: String? = null
            var eval = 0

            while (true) {
                val line = reader?.readLine() ?: break

                if (line.startsWith("info") && "score cp" in line) {
                    val cpIndex = line.indexOf("score cp") + 9
                    val endIndex = line.indexOf(" ", cpIndex)
                    val cpStr = if (endIndex > cpIndex) {
                        line.substring(cpIndex, endIndex)
                    } else {
                        line.substring(cpIndex)
                    }
                    eval = cpStr.trim().toIntOrNull() ?: 0
                }

                if (line.startsWith("bestmove")) {
                    bestMoveStr = line.split(" ")[1]
                    break
                }
            }

            if (bestMoveStr != null && bestMoveStr.length >= 4) {
                val from = bestMoveStr.substring(0, 2)
                val to = bestMoveStr.substring(2, 4)
                Log.d(TAG, "Melhor lance: $from→$to (eval: $eval)")
                BestMove(from, to, eval, bestMoveStr)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao buscar melhor lance", e)
            null
        }
    }

    private fun sendCommand(cmd: String) {
        writer?.write("$cmd\n")
        writer?.flush()
    }

    private fun waitFor(token: String) {
        while (true) {
            val line = reader?.readLine() ?: break
            if (token in line) break
        }
    }

    fun destroy() {
        try {
            sendCommand("quit")
            process?.destroyForcibly()
            reader?.close()
            writer?.close()
        } catch (_: Exception) {}
        isReady = false
    }
}
