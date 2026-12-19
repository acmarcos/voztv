package com.example.data

import java.text.Normalizer

data class AiAnswerResult(
    val text: String,
    val isPlaceholder: Boolean
)

/**
 * Contrato único para respostas de IA generativa.
 * A implementação atual é local (sem internet, sem conta Google e sem chave de API):
 * responde algumas perguntas simples e avisa quando a pergunta exige IA.
 */
interface AiRepository {
    suspend fun answerQuestion(question: String): AiAnswerResult
}

class PlaceholderAiRepository : AiRepository {

    override suspend fun answerQuestion(question: String): AiAnswerResult {
        val q = normalize(question)
        val sampleReply = when {
            "piada" in q || "engrac" in q ->
                "Por que o controle remoto foi ao médico? Porque estava sem pilhas de energia!"
            "receita" in q || "comida" in q || "jantar" in q ->
                "Sugestão rápida: uma omelete cremosa com queijo, tomate e orégano fica pronta em cerca de 5 minutos."
            "tempo" in q || "clima" in q || "chuva" in q || "temperatura" in q ->
                "Ainda não consigo consultar a previsão do tempo em tempo real. Posso abrir um app de clima ou o navegador para você."
            "quem e voce" in q || "seu nome" in q || "o que voce faz" in q ->
                "Eu sou o VozTV, seu assistente de voz para o receptor UniTV V10. Posso abrir aplicativos, tocar músicas no YouTube, ajustar o volume e responder perguntas."
            "capital" in q && "brasil" in q ->
                "A capital do Brasil é Brasília."
            "historia" in q || "filme" in q || "serie" in q ->
                "Ainda não tenho respostas inteligentes configuradas, mas posso abrir Netflix, YouTube ou outro app de filmes e séries."
            else ->
                "Recebi sua pergunta: \"$question\". Ainda não tenho respostas de IA configuradas, mas consigo abrir apps, tocar músicas no YouTube e controlar o volume."
        }
        return AiAnswerResult(
            text = sampleReply,
            isPlaceholder = true
        )
    }

    private fun normalize(input: String): String {
        val noMarks = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return noMarks.lowercase().trim()
    }
}
