package com.endviyou.bugs

import com.endviyou.bugs.viewmodels.TournamentViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TournamentViewModelTest {

    private lateinit var viewModel: TournamentViewModel

    @Before
    fun setup() {
        viewModel = TournamentViewModel()
    }

    @Test
    fun startTournamentCreatesListAndFirstMove() {
        val players = listOf("boba", "alice", "xddd")
        viewModel.startTournament(players)

        assertEquals(3, viewModel.players.size)
        assertEquals(0, viewModel.currentPlayerIndex)
        assertTrue(viewModel.isTournamentActive)
        assertEquals("boba", viewModel.getCurrentPlayer()?.nickname)
    }

    @Test
    fun saveScoreAndNextSavesScoreAndSwitches() {
        viewModel.startTournament(listOf("boba", "alice", "xddd"))

        val hasNext = viewModel.saveScoreAndNext(500)

        assertTrue(hasNext)
        assertEquals(500, viewModel.players[0].score)
        assertEquals("alice", viewModel.getCurrentPlayer()?.nickname)
        assertEquals(1, viewModel.currentPlayerIndex)
    }

    @Test
    fun getFinalResultsReturnsSortedByScore() {
        viewModel.startTournament(listOf("boba", "alice", "xddd"))

        viewModel.saveScoreAndNext(100)
        viewModel.saveScoreAndNext(500)
        viewModel.saveScoreAndNext(300)

        val results = viewModel.getFinalResults()

        assertEquals(3, results.size)
        assertEquals("alice", results[0].nickname)
        assertEquals(500, results[0].score)
        assertEquals("xddd", results[1].nickname)
        assertEquals("boba", results[2].nickname)
    }
}