package com.endviyou.bugs.fragments

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.endviyou.bugs.R
import com.endviyou.bugs.views.GameView
import com.endviyou.bugs.database.AppDatabase
import com.endviyou.bugs.database.PlayerScore
import com.endviyou.bugs.database.BestRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.endviyou.bugs.network.GoldRepository
import com.endviyou.bugs.viewmodels.GameViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import com.endviyou.bugs.viewmodels.TournamentViewModel

class GameFragment : Fragment() {

    private lateinit var gameView: GameView
    private lateinit var tvScore: TextView
    private lateinit var tvTimer: TextView
    private lateinit var btnStartStop: Button

    private var roundDuration = 60

    // ViewModel теперь хранит и таймер, и состояние
    //KOIN. Он сам достает ViewModel.
    private val gameViewModel: GameViewModel by viewModel()

    private lateinit var btnTournament: Button
    private val tournamentViewModel: TournamentViewModel by viewModel()


    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_game, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 1. Находим элементы
        gameView = view.findViewById(R.id.gameView)
        tvScore = view.findViewById(R.id.tvScore)
        tvTimer = view.findViewById(R.id.tvTimer)
        btnStartStop = view.findViewById(R.id.btnStartStop)

        loadSettings()

        // Восстанавливаем счёт
        gameView.setScore(gameViewModel.score)
        tvScore.text = "Очки: ${gameViewModel.score}"

        // 3. Если в игре изменился счёт, обновляем ViewModel и текст
        gameView.onScoreChanged = { score ->
            gameViewModel.updateScore(score)
            tvScore.text = "Очки: $score"
        }

        // 4. Подписываемся на изменения (LiveData)
        setupButton()
        setupObservers()

        // Если игра шла до поворота — принудительно запускаем жуков
        if (gameViewModel.isGameRunning.value == true) {
            gameView.startGame()
        }

        CoroutineScope(Dispatchers.IO).launch {
            val price = GoldRepository.getGoldPrice()
            withContext(Dispatchers.Main) {
                gameView.setGoldPrice(price)
            }
        }
        btnTournament = view.findViewById(R.id.btnTournament)
        btnTournament.setOnClickListener {
            showTournamentPlayerSelection()
        }
    }

    private fun setupObservers() {
        // Следим за таймером
        gameViewModel.timeLeft.observe(viewLifecycleOwner) { seconds ->
            tvTimer.text = "$seconds"
        }

        // Состояние игры
        gameViewModel.isGameRunning.observe(viewLifecycleOwner) { isRunning ->
            if (isRunning) {
                btnStartStop.text = "Стоп"
                if (::gameView.isInitialized && !gameView.isRunning) {
                    gameView.startGame()
                }
            } else {
                btnStartStop.text = if (gameViewModel.secondsLeft in 1 until gameViewModel.roundDuration) {
                    "Продолжить"
                } else {
                    "Старт"
                }
                if (::gameView.isInitialized && gameView.isRunning) {
                    gameView.stopGame()
                }
            }
        }

        // Конец игры
        gameViewModel.gameFinished.observe(viewLifecycleOwner) { finished ->
            if (finished) {
                val finalScore = gameViewModel.score

                if (tournamentViewModel.isTournamentActive) {
                    val currentPlayer = tournamentViewModel.getCurrentPlayer()

                    // Сохраняем результат в БД для текущего игрока турнира
                    if (currentPlayer != null) {
                        val originalNickname = getCurrentNickname()
                        val prefs = requireContext().getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        prefs.edit().putString("nickname", currentPlayer.nickname).apply()

                        saveScoreToDatabaseForTournament(finalScore)

                        if (originalNickname != null) {
                            prefs.edit().putString("nickname", originalNickname).apply()
                        }
                    }

                    // Переходим к следующему
                    val hasNext = tournamentViewModel.saveScoreAndNext(finalScore)

                    Toast.makeText(
                        requireContext(),
                        "${currentPlayer?.nickname}: $finalScore очков",
                        Toast.LENGTH_SHORT
                    ).show()

                    if (hasNext) {
                        val nextPlayer = tournamentViewModel.getCurrentPlayer()!!
                        val currentDifficulty = requireContext()
                            .getSharedPreferences("game_settings", Context.MODE_PRIVATE)
                            .getInt("speed", 5)
                        showPreparationDialog(nextPlayer.nickname, currentDifficulty)
                    } else {
                        showFinalResults()
                    }
                } else {
                    // Обычная одиночная игра
                    Toast.makeText(requireContext(), "Раунд окончен! Очки: $finalScore", Toast.LENGTH_LONG).show()
                    saveScoreToDatabase()
                    gameView.setScore(0)
                    tvScore.text = "Очки: 0"
                    gameViewModel.resetGame()
                }
            }
        }
    }

    private fun saveScoreToDatabaseForTournament(score: Int) {
        val nickname = getCurrentNickname() ?: return
        val prefs = requireContext().getSharedPreferences("game_settings", Context.MODE_PRIVATE)
        val difficulty = prefs.getInt("speed", 5)

        val userPrefs = requireContext().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val course = userPrefs.getString("course", "Не указан") ?: "Не указан"
        val gender = userPrefs.getString("gender", "Не указан") ?: "Не указан"
        val zodiac = userPrefs.getString("zodiac", "Не указан") ?: "Не указан"

        val database = AppDatabase.getInstance(requireContext())
        val playerScoreDao = database.playerScoreDao()
        val bestRecordDao = database.bestRecordDao()

        CoroutineScope(Dispatchers.IO).launch {
            playerScoreDao.insert(
                PlayerScore(
                    nickname = nickname,
                    score = score,
                    difficulty = difficulty,
                    course = course,
                    gender = gender,
                    zodiacSign = zodiac
                )
            )

            val existing = bestRecordDao.getRecord(nickname, difficulty)
            if (existing == null || score > existing.score) {
                bestRecordDao.insert(
                    BestRecord(
                        nickname = nickname,
                        difficulty = difficulty,
                        score = score,
                        course = course,
                        gender = gender,
                        zodiacSign = zodiac
                    )
                )
            }
        }
    }

    private fun setupButton() {
        btnStartStop.setOnClickListener {
            if (gameViewModel.isGameRunning.value == true) {
                gameViewModel.stopGame() // Пауза
            } else {
                // Если время осталось (была пауза), продолжаем. Иначе — новая игра.
                if (gameViewModel.secondsLeft in 1 until gameViewModel.roundDuration) {
                    gameViewModel.continueGame()
                } else {
                    gameViewModel.startNewGame(roundDuration)
                }
            }
        }
    }

    private fun loadSettings() {
        val prefs = requireContext().getSharedPreferences("game_settings", Context.MODE_PRIVATE)
        val speed = prefs.getInt("speed", 5)
        val maxBugs = prefs.getInt("max_bugs", 10)
        roundDuration = prefs.getInt("round_duration", 60)

        gameView.applySettings(speed, maxBugs)
    }

    private fun saveScoreToDatabase() {
        val nickname = getCurrentNickname() ?: return
        val score = gameViewModel.score

        val prefs = requireContext().getSharedPreferences("game_settings", Context.MODE_PRIVATE)
        val difficulty = prefs.getInt("speed", 5)

        val userPrefs = requireContext().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val course = userPrefs.getString("course", "Не указан") ?: "Не указан"
        val gender = userPrefs.getString("gender", "Не указан") ?: "Не указан"
        val zodiac = userPrefs.getString("zodiac", "Не указан") ?: "Не указан"

        val database = AppDatabase.getInstance(requireContext())
        val playerScoreDao = database.playerScoreDao()
        val bestRecordDao = database.bestRecordDao()

        CoroutineScope(Dispatchers.IO).launch {
            playerScoreDao.insert(
                PlayerScore(
                    nickname = nickname,
                    score = score,
                    difficulty = difficulty,
                    course = course,
                    gender = gender,
                    zodiacSign = zodiac
                )
            )

            val existing = bestRecordDao.getRecord(nickname, difficulty)
            if (existing == null || score > existing.score) {
                bestRecordDao.insert(
                    BestRecord(
                        nickname = nickname,
                        difficulty = difficulty,
                        score = score,
                        course = course,
                        gender = gender,
                        zodiacSign = zodiac
                    )
                )
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(requireContext(), "Результат сохранён!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun getCurrentNickname(): String? {
        val prefs = requireContext().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        return prefs.getString("nickname", null)
    }

    private fun startNewTournamentRound() {
        val currentPlayer = tournamentViewModel.getCurrentPlayer() ?: return

        // 1. Обновляем настройки
        loadSettings()

        // 2. ЖЕСТКО останавливаем игру
        gameView.stopGame()

        // 3. Сбрасываем ViewModel
        gameViewModel.resetGame()

        // 4. Принудительно сбрасываем GameView
        gameView.resetScore()

        // 5. Обновляем UI
        tvScore.text = "${currentPlayer.nickname}: 0"
        tvTimer.text = "$roundDuration"

        // 6. Показываем диалог
        val currentDifficulty = requireContext()
            .getSharedPreferences("game_settings", Context.MODE_PRIVATE)
            .getInt("speed", 5)
        showPreparationDialog(currentPlayer.nickname, currentDifficulty)
    }

    private fun showPreparationDialog(playerName: String, difficulty: Int) {
        val textView = TextView(requireContext()).apply {
            text = "3"
            textSize = 60f
            gravity = android.view.Gravity.CENTER
            setTextColor(android.graphics.Color.parseColor("#e65100"))
            setPadding(0, 50, 0, 50)
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Приготовиться: $playerName\nСложность: $difficulty")
            .setView(textView)
            .setCancelable(false)
            .create()

        dialog.show()

        val handler = android.os.Handler(android.os.Looper.getMainLooper())

        handler.postDelayed({ textView.text = "2" }, 1000)
        handler.postDelayed({ textView.text = "1" }, 2000)
        handler.postDelayed({ textView.text = "ПОЕХАЛИ!" }, 3000)

        handler.postDelayed({
            dialog.dismiss()

            // ЗАПУСКАЕМ ИГРУ
            gameViewModel.startNewGame(roundDuration)

            // И СРАЗУ СБРАСЫВАЕМ СЧЕТ В GAMEVIEW (перебиваем всё старое)
            gameView.resetScore()

        }, 3500)
    }
    private fun getCurrentDifficulty(): Int {
        val prefs = requireContext().getSharedPreferences("game_settings", Context.MODE_PRIVATE)
        return prefs.getInt("speed", 5)
    }


    private fun showTournamentPlayerSelection() {
        CoroutineScope(Dispatchers.IO).launch {
            val dao = AppDatabase.getInstance(requireContext()).bestRecordDao()
            val records = dao.getUniquePlayers()

            withContext(Dispatchers.Main) {
                if (records.size < 3) {
                    Toast.makeText(
                        requireContext(),
                        "Для турнира нужно минимум 3 игрока. Зарегистрируйте их!",
                        Toast.LENGTH_LONG
                    ).show()
                    return@withContext
                }

                // 1. Создаем массив ников и массив выбранных (по умолчанию все false)
                val nicknames = records.map { it.nickname }.toTypedArray()
                val checkedItems = BooleanArray(records.size) { false }

                // 2. Показываем диалог с чекбоксами
                androidx.appcompat.app.AlertDialog.Builder(requireContext())
                    .setTitle("Выберите игроков для турнира")
                    .setMultiChoiceItems(nicknames, checkedItems) { _, which, isChecked ->
                        checkedItems[which] = isChecked
                    }
                    .setPositiveButton("Начать") { _, _ ->
                        // 3. Собираем выбранных
                        val selectedPlayers = mutableListOf<String>()
                        checkedItems.forEachIndexed { index, isChecked ->
                            if (isChecked) {
                                selectedPlayers.add(nicknames[index])
                            }
                        }

                        if (selectedPlayers.size < 3) {
                            Toast.makeText(
                                requireContext(),
                                "Выберите минимум 3 игрока!",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            // 1. Запускаем турнир во ViewModel
                            tournamentViewModel.startTournament(selectedPlayers)

                            // 2. Показываем, кто играет первым
                            val firstPlayer = tournamentViewModel.getCurrentPlayer()!!.nickname
                            Toast.makeText(requireContext(), "Начинает: $firstPlayer", Toast.LENGTH_LONG).show()

                            // 3. Запускаем игру для первого игрока (сбрасываем прошлый счет)
                            startNewTournamentRound()
                        }
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            }
        }
    }

    private fun showFinalResults() {
        val results = tournamentViewModel.getFinalResults()

        // Формируем красивый текст с местами
        val message = buildString {
            appendLine("🏆 ИТОГИ ТУРНИРА 🏆\n")
            results.forEachIndexed { index, player ->
                val place = when(index) {
                    0 -> "🥇 1 место"
                    1 -> "🥈 2 место"
                    2 -> "🥉 3 место"
                    else -> "   ${index + 1} место"
                }
                appendLine("$place: ${player.nickname} — ${player.score} очков")
            }
        }

        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Турнир завершен")
            .setMessage(message)
            .setPositiveButton("ОК") { _, _ ->
                tournamentViewModel.endTournament()
                tvScore.text = "Очки: 0"
            }
            .setCancelable(false)
            .show()
    }
}