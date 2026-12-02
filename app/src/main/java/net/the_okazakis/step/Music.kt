package net.the_okazakis.step

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Html
import android.text.Spannable
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class Music : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_music)

        val musicList: TextView = findViewById(R.id.music_list)

        val htmlText = """
        🔴BPM 120 前後（早歩き・軽ジョグ）<br><br>
        <a href="https://youtu.be/lkHlnWFnA0c">AKB48「ヘビーローテーション」</a><br><br>
        <a href="https://youtu.be/n69cLnXHas4">SMAP「世界に一つだけの花」</a><br><br>
        <a href="https://youtu.be/9aJVr5tTTWk">米津玄師「ピースサイン」</a><br><br>
        <a href="https://youtu.be/x8VYWazR5mE">YOASOBI「夜に駆ける」</a><br><br>
        <a href="https://youtu.be/OxnzZqisYTg">B'z「ultra soul」</a><br><br>

        🔴BPM 110 前後（テンポ良いウォーキング）<br><br>
        <a href="https://youtu.be/EAgACSowE5k">嵐「Love so sweet」</a><br><br>
        <a href="https://youtu.be/hhDzDL9Y2Lo">ゆず「夏色」</a><br><br>
        <a href="https://youtu.be/viQPExRmxdk">いきものがかり「じょいふる」</a><br><br>
        <a href="https://youtu.be/AfjteCMzYUo">Mr.Children「Tomorrow never knows」</a><br><br>
        <a href="https://youtu.be/OdsXKE7jNOs">DREAMS COME TRUE「決戦は金曜日」</a><br><br>

        🔴BPM 100 前後（軽めのウォーク）<br><br>
        <a href="https://youtu.be/0xSiBpUdW4E">あいみょん「マリーゴールド」</a><br><br>
        <a href="https://youtu.be/jhOVibLEDhA">星野源「恋」</a><br><br>

        🔴BPM 90 前後（ウォームアップ）<br><br>
        <a href="https://youtu.be/qiUgB0S-1Dc">Mr.Children「抱きしめたい」</a><br><br>
         <a href="https://youtu.be/SX_ViT4Ra7k?list=RDSX_ViT4Ra7k">米津玄師「Lemon」</a><br><br>
                <a href="https://youtu.be/Eze6-eHmtJg?list=RDEze6-eHmtJg">スピッツ「チェリー」</a><br><br>
                 <a href="https://youtu.be/78UwqbJnI18?list=RD78UwqbJnI18">中島みゆき「糸」</a><br><br>
                 <a href="https://youtu.be/o1sUaVJUeB0?list=RDo1sUaVJUeB0">宇多田ヒカル「First Love」</a><br><br>

        """.trimIndent()

        musicList.text = Html.fromHtml(htmlText, Html.FROM_HTML_MODE_LEGACY)
        musicList.movementMethod = LinkMovementMethod.getInstance()

        // YouTubeアプリ直起動
        replaceUrlSpans(musicList)

        findViewById<Button>(R.id.btnBack2).setOnClickListener {
            finish()
        }
    }

    private fun replaceUrlSpans(textView: TextView) {
        val spannable = textView.text as Spannable
        val spans = spannable.getSpans(0, spannable.length, URLSpan::class.java)

        for (span in spans) {
            val start = spannable.getSpanStart(span)
            val end = spannable.getSpanEnd(span)
            val flags = spannable.getSpanFlags(span)
            val url = span.url

            spannable.removeSpan(span)
            spannable.setSpan(object : URLSpan(url) {
                override fun onClick(widget: android.view.View) {
                    openYouTube(url)
                }
            }, start, end, flags)
        }
    }

    private fun openYouTube(url: String) {

        val resultIntent = Intent().apply {
            putExtra("YOUTUBE_URL", url)
        }

        setResult(RESULT_OK, resultIntent)

        android.os.Handler(
            android.os.Looper.getMainLooper()
        ).postDelayed({

            finish()

        }, 500)
    }


}
