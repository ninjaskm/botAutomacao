package com.matheus.bot.screens

import com.matheus.bot.*

class HomeScreen : ScreenModule {
    override val id: Sc = Sc.HOME

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (screen.hasWord(
                "DERROTA", "VITORIA", "CONTINUAR", "AVANCAR", "DERROTADO",
                "REPETIR", "PARAR E RECEBER", "AUMENTO DE SAUDE", "LUTA DE",
                "SUBREVIVEN", "SUDNEVIVEN", "SUBKEYIVEN", "SUBSTITUICOES",
                "CLASSIFICAR POR", "CRIE SUA EQUIPE", "EQUIPAMENTO",
                "MELHORIAS DE SUPORTE", "CHANCE DE CRITICO", "DANO CRITICO",
                "NIVEL ATUAL", "MELHORAR", "VOLTAR",
                "CONDICOES DA ZONA FANTASMA", "PROJETOR", "SORTEAR",
                "LAST", "LAUGH", "GIRE A RODA"
            )
        ) {
            return false
        }

        val bottomTabs = listOf("DESAFIO", "JOGAR", "SOBREVIVENTE", "BATALHA ONLINE", "COLECAO", "LOJA")
        val bottomHits = bottomTabs.count { tab -> screen.hasWord(tab, yRange = 0.68f..0.93f) }
        val hasTopBar = screen.hasWord("SUPERACAO", yRange = 0.0f..0.25f)

        return bottomHits >= 2 || (hasTopBar && bottomHits >= 1)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val btn = screen.findWord("SOBREVIVENTE", yRange = 0.70f..0.92f)
        val target = btn?.let { NormPoint(it.bounds.centerX, 0.80f) } ?: NormPoint(0.395f, 0.80f)
        return ScreenAction.Tap(target, label = "SOBREVIVENTE", reason = "Entrar no modo Sobrevivente")
    }
}
