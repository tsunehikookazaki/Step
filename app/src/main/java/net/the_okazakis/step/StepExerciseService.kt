package net.the_okazakis.step

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem

class StepExerciseService : Service() {
    private val CHANNEL_ID = "step_exercise_channel"
 //   private var bgmPlayer: ExoPlayer? = null      //内臓音源の場合
    private val handler = Handler(Looper.getMainLooper())

    private var currentStep = 0    //現在の歩数
    private var currentSet = 1     //現在のセット数
    private var targetStepsPerSet = 20   //1セット当たりの歩数
    private var totalSets = 3      //全セット数
    private var intervalMs = 500L    //インターバル秒数
    private var restTime = 30    //休憩秒数
    private var restTimeMs = 3000L
    private var isPreparing = true // 開始前の「まもなく始めます」フェーズ用
    private var isResting = false // 休憩フェーズ用

    private var isRightStart = true // 右あしスタート
    private var voiceVolume: Float = 0.5f
    override fun onCreate() {
        super.onCreate()
        makeNotificationChannel()

        // Android 15対応: 起動時に即座にフォアグラウンド通知を表示
        val notification = createNotification("準備中...")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
            } else {
                startForeground(1, notification)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        intent ?: return START_STICKY


        // 🔽 音量変更だけの場合
        if (intent.getBooleanExtra("UPDATE_VOLUME_ONLY", false)) {
            voiceVolume = intent.getFloatExtra("VOLUME", voiceVolume)
            return START_STICKY
        }

        // 🔽 ここから「本当のスタート処理」
        currentStep = 0
        currentSet = 1
        isPreparing = true
        isResting = false

        val rpm = intent.getIntExtra("RPM", 120)        //1分当たりのステップ数rpm
        targetStepsPerSet = intent.getIntExtra("STEPS", 20)    //1セット当たりのステップ数
        totalSets = intent.getIntExtra("SETS", 3)       //セット数
        restTime = intent.getIntExtra("REST", 0)       //休憩秒数
        restTimeMs=restTime*1000L
        val bgmUriString = intent.getStringExtra("BGM_URI")//----------------------------------
        voiceVolume = intent.getFloatExtra("VOLUME", 0.5f)     //音声のボリューム

        startStepTimer(rpm)

        return START_STICKY
    }



    private fun startStepTimer(rpm: Int) {
        val safeRpm = if (rpm <= 0) 120 else rpm
        intervalMs = (60.0 / safeRpm * 1000).toLong()
        handler.removeCallbacks(stepRunnable)
        handler.post(stepRunnable)
    }

    //ステップ処理
    private val stepRunnable = object : Runnable {
        override fun run() {
            // --- 1. 開始前カウントダウン ---
            if (isPreparing) {
                isPreparing = false
                playVoiceCommand(R.raw.start) // 「まもなく始めます」

                // 1.5秒後に「ピッ」を鳴らす
                handler.postDelayed({
                    playVoiceCommand(R.raw.pi2)
                }, 1500)

                // 合計6秒待ってから最初の一歩を開始
                isRightStart = true   //最初は右足から
                sendUpdateToActivity("まもなく右足から開始", currentSet)
                handler.postDelayed({
                    sendUpdateToActivity(getString(R.string.msg_start_exercise), currentSet)
                    handler.post(this)
                }, 6000)
                return
            }

            // --- 2. 終了判定 ---
            if (currentSet > totalSets) {
                playVoiceCommand(R.raw.end)
                sendUpdateToActivity("お疲れ様でした！", totalSets)
                
                // 共有レコードに保存
                SharedRecordManager.updateStats(this@StepExerciseService, "step", "$totalSets セット完了")
                
                stopSelf()
                return
            }

            // --- 3. 休憩の処理 ---
            if (isResting) {
                isResting = false
                currentStep = 0
                currentSet++
                isRightStart = !isRightStart  //最初の足交代
                sendUpdateToActivity(getString(R.string.msg_start_exercise), currentSet)
                handler.post(this)
                return
            }

            // --- 4. 通常の歩行（号令） ---

            val isRight =
                if (isRightStart) {
                    currentStep % 2 == 0   // 右スタート：0歩目=右
                } else {
                    currentStep % 2 != 0   // 左スタート：0歩目=左
                }
            val voiceRes = if (isRight) R.raw.left else R.raw.right
            playVoiceCommand(voiceRes)     //右左の号令

            currentStep++      //現在のステップ数
            sendUpdateToActivity("$currentStep / $targetStepsPerSet 歩", currentSet)

            // セット終了判定
            if (currentStep >= targetStepsPerSet) {     //現在歩数、1セット当たりの歩数比較
                if (currentSet < totalSets) {     //現在セット、全セット数比較
                    isResting = true
                    if (restTime > 0) {
                        sendUpdateToActivity(getString(R.string.msg_rest), currentSet)
                    }

                    // 休憩秒数が12秒超の場合のみ、発声付き（「休憩です」「もうすぐ...足から開始」）
                    if (restTime > 12) {
                        playVoiceCommand(R.raw.rest) // 「休憩です」

                        // 🔔 休憩終了7秒前：「もうすぐ○○足から始まるよ」
                        handler.postDelayed({
                            if (isRightStart) {
                                playVoiceCommand(R.raw.startright)
                                sendUpdateToActivity("もうすぐ右足から開始", currentSet)
                            } else {
                                playVoiceCommand(R.raw.startleft)
                                sendUpdateToActivity("もうすぐ左足から開始", currentSet)
                            }
                        }, maxOf(0L, restTimeMs - 7000L))
                    }

                    // 休憩秒数が4秒超の場合のみ、ピ音 countdown
                    if (restTime > 4) {
                        // 🔔 残り4秒前：ピ音 countdown
                        handler.postDelayed({
                            playVoiceCommand(R.raw.countdown)
                        }, maxOf(0L, restTimeMs - 4000L))
                    }

                    // 休憩終了 → 次セット
                    val delay = if (restTime > 0) restTimeMs else intervalMs
                    handler.postDelayed(this, delay)    //休憩時間まで休憩
                } else {
                    currentSet++
                    handler.postDelayed(this, intervalMs)
                }
            } else {
                handler.postDelayed(this, intervalMs)
            }
        }
    }

    //号令処理
    private fun playVoiceCommand(resId: Int) {
        val voicePlayer = ExoPlayer.Builder(this).build()

        voicePlayer.volume = voiceVolume.coerceIn(0f, 1f)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        voicePlayer.setAudioAttributes(audioAttributes, false)

        val uri = Uri.parse("android.resource://$packageName/$resId")
        voicePlayer.setMediaItem(MediaItem.fromUri(uri))
        voicePlayer.prepare()
        voicePlayer.play()
        voicePlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    voicePlayer.release()
                }
            }
        }
        )
    }


    // --------------------------------
    // Activity更新
    // --------------------------------
    private fun sendUpdateToActivity(status: String, set: Int) {
        val intent = Intent("UPDATE_STEP_INFO")
        intent.setPackage(packageName)
        intent.putExtra("STATUS_TEXT", status)
        intent.putExtra("CURRENT_SET", set)
        sendBroadcast(intent)

        // 通知バーの表示も更新
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(1, createNotification("第 $set セット: $status"))
    }


    //上段の表示
    // --------------------------------
    // 通知
    // --------------------------------
    private fun createNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ステップ運動中")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setSilent(true) // 通知が出るたびに音を鳴らさない
            .build()
    }

    // --------------------------------
    // 通知チャンネル
    // --------------------------------
    private fun makeNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "運動タイマー通知",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}