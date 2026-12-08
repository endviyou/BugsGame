package com.endviyou.bugs.viewmodels

import androidx.lifecycle.ViewModel
import com.endviyou.bugs.models.TournamentPlayer

class TournamentViewModel : ViewModel() {

    var players: List<TournamentPlayer> = emptyList()
        private set

    var currentPlayerIndex: Int = 0
        private set

    // Флаг, идет ли сейчас турнир
    var isTournamentActive: Boolean = false
        private set

    fun startTournament(nicknames: List<String>) {
        players = nicknames.map { TournamentPlayer(nickname = it, score = 0) }
        currentPlayerIndex = 0
        isTournamentActive = true
    }

    fun getCurrentPlayer(): TournamentPlayer? {
        return players.getOrNull(currentPlayerIndex)
    }

    // Сохранить очки текущего игрока и перейти к следующему
    // Возвращает true, если турнир еще продолжается, и false, если все сыграли
    fun saveScoreAndNext(currentScore: Int): Boolean {
        if (currentPlayerIndex < players.size) {
            players[currentPlayerIndex].score = currentScore
        }

        currentPlayerIndex++

        return currentPlayerIndex < players.size
    }

    // Получить итоговую таблицу (отсортированную по очкам)
    fun getFinalResults(): List<TournamentPlayer> {
        return players.sortedByDescending { it.score }
    }

    fun endTournament() {
        isTournamentActive = false
        currentPlayerIndex = 0
    }
}