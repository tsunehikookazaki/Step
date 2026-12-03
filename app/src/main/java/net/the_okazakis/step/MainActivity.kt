package net.the_okazakis.step

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.util.TypedValue
import java.text.SimpleDateFormat
import java.util.*
import android.os.Handler
import androidx.appcompat.app.AlertDialog

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var editMusicMin: EditText
    private lateinit var editMusicSec: EditText
    private lateinit var editBpm: EditText
    private lateinit var editSets: EditText
    private lateinit var editPhaseCount: EditText
    private lateinit var editRestSeconds: EditText
    private lateinit var btnSelectFile: Button
    private var countVolume = 1.0f  // SeekBarの初期値(3)に合わせて1.0fに設定
    private val PREFS_NAME = "StepAppPrefs"
    private lateinit var showRecordText: TextView
    private var isUpdatingSets = false

    // サービスからの進捗通知を受け取るレシーバー
    private val stepUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getStringExtra("STATUS_TEXT") ?: ""
            val set = intent?.getIntExtra("CURRENT_SET", 1) ?: 1

            if (status == getString(R.string.msg_rest) || status.contains("休憩")) {
                statusText.setTextColor(Color.RED)
                statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48f)
            } else {
                statusText.setTextColor(Color.BLACK)
                statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            }
            statusText.text = "第 $set セット\n$status"

            if (status == "お疲れ様でした！") {
                saveRecord(set)
            }
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = getString(R.string.app_name)

        checkPermissions()

        // ビューの初期化
        statusText = findViewById(R.id.statusText)
        editMusicMin = findViewById(R.id.editMusicMin)
        editMusicSec = findViewById(R.id.editMusicSec)
        editBpm = findViewById(R.id.editBpm)
        editSets = findViewById(R.id.editSets)
        editPhaseCount = findViewById(R.id.editPhaseCount)
        editRestSeconds = findViewById(R.id.editInterval)
        btnSelectFile = findViewById<Button>(R.id.btnSelectFile)
        //recordText = findViewById(R.id.recordText)
        showRecordText = findViewById(R.id.showRecordText)
        val textViewVolume = findViewById<TextView>(R.id.textView)
        val seekBar = findViewById<SeekBar>(R.id.seek_bar)


        val startButton = findViewById<Button>(R.id.startButton)
        val stopButton = findViewById<Button>(R.id.stopButton)
        val showRecordButton = findViewById<Button>(R.id.show)

        // シークバーの設定
        seekBar.max = 5
        seekBar.progress = 5

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val volumeLabel: String
                when (progress) {
                    5 -> { countVolume = 1.0f; volumeLabel = "100%" }
                    4 -> { countVolume = 0.8f; volumeLabel = "80%" }
                    3 -> { countVolume = 0.6f; volumeLabel = "60%" }
                    2 -> { countVolume = 0.4f; volumeLabel = "40%" }
                    1 -> { countVolume = 0.2f; volumeLabel = "20%" }
                    0 -> { countVolume = 0.1f; volumeLabel = "10%" }
                    else -> { countVolume = 0.6f; volumeLabel = "60%" }
                }
                textViewVolume.text = "音楽を聞きながらステップする時のボリューム調整\nvolume $volumeLabel"
                sendVolumeToService(countVolume)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        loadSettings()




        btnSelectFile.setOnClickListener {
            val intent = Intent(this, Music::class.java)
            youtubeLauncher.launch(intent)
        }



      //  btnSelectFile.setOnClickListener { filePickerLauncher.launch("audio/*") }
        startButton.setOnClickListener { startExercise() }
        stopButton.setOnClickListener { stopExercise() }
        showRecordButton.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("確認")
                .setMessage("全ての記録を削除しますか？")
                .setPositiveButton("はい") { _, _ ->

                    // 1. Stepアプリ内のSharedPreferencesをクリア
                    getSharedPreferences(
                        "StepAppRecords",
                        Context.MODE_PRIVATE
                    ).edit().clear().apply()

                    // 2. 【追加】外部ファイル(stats.json)の削除と、LetsDoItへの「未実施」通知を実行
                    SharedRecordManager.clearAppStats(this, "step")

                    // 画面表示を「記録なし」に更新
                    showRecordText.text = "記録なし"

                    Toast.makeText(
                        this,
                        "記録を削除しました",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .setNegativeButton("いいえ", null)
                .show()
        }

        loadRecords()
    }

    private fun checkPermissions() {
        val permissions = mutableListOf<String>()

        // バックグラウンドで音楽やタイマーが強制終了するのを防ぐため、通知権限は必須 (Android 13以上)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            permissions.add(Manifest.permission.READ_MEDIA_AUDIO
            )


        }

        // 未許可の権限だけをフィルタリングしてリクエスト
        val needed = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 100)
        }
    }
    private fun startExercise() {
        val restSeconds = (editRestSeconds.text.toString().toIntOrNull() ?: 30).coerceAtLeast(0)

        saveSettings()
        val serviceIntent = Intent(this, StepExerciseService::class.java).apply {
            putExtra("RPM", editBpm.text.toString().toIntOrNull() ?: 120)
            putExtra("STEPS", editPhaseCount.text.toString().toIntOrNull() ?: 20)
            putExtra("SETS", editSets.text.toString().toIntOrNull() ?: 2)
            putExtra("REST", restSeconds)
            putExtra("VOLUME", countVolume)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }


        statusText.setTextColor(Color.BLACK)
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        statusText.text = "準備中..."
    }

    private fun sendVolumeToService(volume: Float) {
        val intent = Intent(this, StepExerciseService::class.java).apply {
            putExtra("UPDATE_VOLUME_ONLY", true)
            putExtra("VOLUME", volume)
        }
        startService(intent)
    }

    private fun stopExercise() {
        val serviceIntent = Intent(this, StepExerciseService::class.java)
        stopService(serviceIntent)
        statusText.setTextColor(Color.BLACK)
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        statusText.text = "停止しました"
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onResume() {
        super.onResume()
        val filter = IntentFilter("UPDATE_STEP_INFO")

        // Android 14 (API 34 / UPSIDE_DOWN_CAKE) 以上で必須となるエクスポート制限に対応
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            registerReceiver(stepUpdateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stepUpdateReceiver, filter)
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(stepUpdateReceiver)
        } catch (e: Exception) {
            // 安全対策：多重解除によるクラッシュを防止
        }
    }

    private fun saveSettings() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            putString("musicMin", editMusicMin.text.toString())
            putString("musicSec", editMusicSec.text.toString())
            putString("bpm", editBpm.text.toString())
            putString("sets", editSets.text.toString())
            putString("phaseCount", editPhaseCount.text.toString())
            putString("restSeconds", editRestSeconds.text.toString())
            apply()
        }
    }

    private fun loadSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        editMusicMin.setText(prefs.getString("musicMin", "3"))
        editMusicSec.setText(prefs.getString("musicSec", "0"))
        editBpm.setText(prefs.getString("bpm", "120"))
        editSets.setText(prefs.getString("sets", "2"))
        editPhaseCount.setText(prefs.getString("phaseCount", "20"))
        editRestSeconds.setText(prefs.getString("restSeconds", "30"))

        setupAutoCalculationWatchers()
    }

    private fun setupAutoCalculationWatchers() {
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (!isUpdatingSets) {
                    calculateAndSetAutoSets()
                }
            }
        }

        editMusicMin.addTextChangedListener(watcher)
        editMusicSec.addTextChangedListener(watcher)
        editBpm.addTextChangedListener(watcher)
        editPhaseCount.addTextChangedListener(watcher)
        editRestSeconds.addTextChangedListener(watcher)

        calculateAndSetAutoSets()
    }

    private fun calculateAndSetAutoSets() {
        val min = editMusicMin.text.toString().toIntOrNull() ?: 0
        val sec = editMusicSec.text.toString().toIntOrNull() ?: 0
        val totalMusicSec = min * 60 + sec
        if (totalMusicSec <= 0) return

        val bpm = editBpm.text.toString().toIntOrNull() ?: 120
        val steps = editPhaseCount.text.toString().toIntOrNull() ?: 20
        val rest = editRestSeconds.text.toString().toIntOrNull() ?: 30
        val prepSec = 6 // 開始前の準備時間 (6秒)

        if (bpm <= 0 || steps <= 0) return

        val stepDurationSec = steps * (60.0 / bpm)
        val cycleDurationSec = stepDurationSec + rest

        val availableSec = totalMusicSec - prepSec
        if (availableSec <= 0) {
            isUpdatingSets = true
            editSets.setText("1")
            isUpdatingSets = false
            return
        }

        val calculatedSets = Math.round((availableSec + rest) / cycleDurationSec).toInt().coerceAtLeast(1)

        isUpdatingSets = true
        editSets.setText(calculatedSets.toString())
        isUpdatingSets = false
    }

    private fun saveRecord(actualCompletedSets: Int) {
        val prefs = getSharedPreferences("StepAppRecords", Context.MODE_PRIVATE)

        // システムキーやデータ整合性を保つため、地域設定に依存しない Locale.US を推奨
        val sdfDate = SimpleDateFormat("yyyy/MM/dd", Locale.US)
        val sdfTime = SimpleDateFormat("HH:mm:ss", Locale.US)
        val now = Date()
        val today = sdfDate.format(now)
        val timeNow = sdfTime.format(now)

        val logEntry = "$timeNow ($actualCompletedSets)"
        val currentLog = prefs.getString(today, "") ?: ""
        val newLog = if (currentLog.isEmpty()) logEntry else "$currentLog\n$logEntry"

        prefs.edit().putString(today, newLog).apply()

        val totalSets = newLog.lines().filter { it.contains("(") }.sumOf {
            it.substringAfter("(").substringBefore(")").toIntOrNull() ?: 0
        }
        SharedRecordManager.updateStats(this, "step", "$totalSets セット")

        loadRecords()

    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.menu_stop_app -> {
                stopService(
                    Intent(this, StepExerciseService::class.java)
                )

                //finishAndRemoveTask()
                finishAffinity()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private val youtubeLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->

        if (result.resultCode == RESULT_OK) {

            val url = result.data?.getStringExtra("YOUTUBE_URL")

            if (url != null) {

                val youtubeIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(url)
                ).apply {
                    setPackage("com.google.android.youtube")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                try {
                    startActivity(youtubeIntent)
                } catch (e: Exception) {

                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(url)
                        )
                    )
                }

                // Stepアプリを前面へ戻す
                Handler(mainLooper).postDelayed({

                    val returnIntent =
                        Intent(this, MainActivity::class.java).apply {

                            addFlags(
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                            )
                        }

                    startActivity(returnIntent)

                }, 1500)
            }
        }
    }
    fun loadRecords() {

        val prefs = getSharedPreferences(
            "StepAppRecords",
            Context.MODE_PRIVATE
        )

        val all = prefs.all

        if (all.isEmpty()) {
            showRecordText.text = "記録なし"
            return
        }

        val builder = StringBuilder()

        all.toSortedMap(compareByDescending { it }).forEach { entry ->

            val date = entry.key

            val totalSets =
                entry.value.toString()
                    .lines()
                    .filter { it.contains("(") }
                    .sumOf {
                        it.substringAfter("(")
                            .substringBefore(")")
                            .toIntOrNull() ?: 0
                    }

            builder.append(date)
            builder.append(" : ")
            builder.append(totalSets)
            builder.append(" セット完了\n\n")
        }

        showRecordText.text = builder.toString()
    }
}