package com.vel.portfoliowidget.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.vel.portfoliowidget.data.Point
import com.vel.portfoliowidget.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Браузер внутри приложения для Avito, ЦИАН, Домклик, Яндекс Недвижимости.
 * Вы открываете поиск по своему дому/району (капчу, если будет, проходите сами),
 * кнопка «Взять цену со страницы» собирает все «₽/м²» с объявлений на экране
 * и сохраняет медиану как новый замер цены за метр.
 */
class PriceBrowserActivity : Activity() {
    companion object {
        fun open(ctx: Context, propertyId: Long, url: String, source: String) {
            ctx.startActivity(Intent(ctx, PriceBrowserActivity::class.java)
                .putExtra("id", propertyId).putExtra("url", url).putExtra("source", source))
        }

        /** Ищет на странице цены за м²: «123 456 ₽/м²», «123 456 ₽ за м²». */
        private const val JS = """(function(){
          var t=document.body?document.body.innerText:'';
          var re=/(\d[\d \u00a0\u202f]{2,})\s*(?:₽|руб\.?)\s*(?:\/|за)\s*м/g, out=[], m;
          while((m=re.exec(t))){var v=parseInt(m[1].replace(/[^\d]/g,''));if(v>5000&&v<10000000)out.push(v);}
          return out.join(',');})()"""
    }

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0)
        val source = intent.getStringExtra("source") ?: "объявления"
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#0B1220")) }
        val hint = TextView(this).apply {
            text = "Найдите квартиры рядом с вашей (тот же дом или район, похожая площадь), потом нажмите кнопку внизу."
            setTextColor(Color.parseColor("#8A99B3")); textSize = 12f; setPadding(24, 16, 24, 8)
        }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl(intent.getStringExtra("url") ?: "https://www.avito.ru")
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(12, 12, 12, 12) }
        val take = Button(this).apply { text = "Взять цену со страницы" }
        val close = Button(this).apply { text = "Закрыть"; setOnClickListener { finish() } }
        take.setOnClickListener {
            web.evaluateJavascript(JS) { raw ->
                val nums = raw.trim('"').split(',').mapNotNull { it.trim().toLongOrNull()?.toDouble() }.sorted()
                if (nums.size < 2) {
                    Toast.makeText(this, "На странице не видно цен за м². Откройте список объявлений и прокрутите.", Toast.LENGTH_LONG).show()
                    return@evaluateJavascript
                }
                // отрезаем крайние 10% — дорогие пентхаусы и ошибки в объявлениях
                val cut = (nums.size * 0.1).toInt()
                val core = nums.subList(cut, nums.size - cut).ifEmpty { nums }
                val median = core[core.size / 2]
                val note = "$source, ${nums.size} объявл., " + SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())
                Store.edit(this) { d ->
                    d.copy(properties = d.properties.map { p ->
                        if (p.id != id) p else p.copy(ppm = p.ppm + Point(System.currentTimeMillis(), median), ppmNote = note, error = null)
                    })
                }
                Toast.makeText(this, "Сохранено: " + String.format(Locale.GERMANY, "%,.0f", median) + " ₽ за м² (по ${nums.size} объявлениям)", Toast.LENGTH_LONG).show()
                finish()
            }
        }
        bar.addView(take, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
        bar.addView(close, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(hint)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bar)
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
