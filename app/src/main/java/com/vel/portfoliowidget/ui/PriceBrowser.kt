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
        fun open(ctx: Context, propertyId: Long, url: String, source: String, area: Double?, rooms: Int?) {
            ctx.startActivity(Intent(ctx, PriceBrowserActivity::class.java)
                .putExtra("id", propertyId).putExtra("url", url).putExtra("source", source)
                .putExtra("area", area ?: -1.0).putExtra("rooms", rooms ?: -1))
        }

        /**
         * Для каждой цены «… ₽/м²» на странице ищет карточку объявления вокруг неё
         * и достаёт из карточки площадь и число комнат. Возвращает [[цена м², площадь, комнаты], …].
         */
        const val JS = """(function(){
          var out=[], used=new Set();
          var re=/(\d[\d \u00a0\u202f]{2,})\s*(?:₽|руб\.?|грн\.?|\$|€|USD|EUR)\s*(?:\/|за)\s*(?:1\s*)?(?:м|кв)/;
          var els=document.querySelectorAll('body *');
          for(var i=0;i<els.length;i++){
            var el=els[i]; if(el.children.length>2) continue;
            var t=el.textContent||''; if(t.length>80) continue;
            var m=t.match(re); if(!m) continue;
            var v=parseInt(m[1].replace(/[^\d]/g,'')); if(!(v>5000&&v<10000000)) continue;
            var card=el, area=null, rooms=null, ctext='';
            for(var k=0;k<10&&card.parentElement;k++){
              card=card.parentElement; var ct=(card.innerText||'');
              if(ct.length>2500) break; ctext=ct;
              var clean=ct.replace(/(₽|руб\.?|грн\.?|\$|€|USD|EUR)\s*(\/|за)\s*(1\s*)?(м²?|кв\.?\s*м)/g,' ');
              var am=clean.match(/(\d{1,3}(?:[.,]\d{1,2})?)\s*м²/);
              if(am){ area=parseFloat(am[1].replace(',','.'));
                var rm=clean.match(/(\d)\s*-?\s*к(?:омн|\.|\s)/i); rooms=rm?parseInt(rm[1]):(/студи/i.test(clean)?0:null);
                break; }
            }
            if(used.has(card)) continue; used.add(card);
            out.push([v,area,rooms,ctext.toLowerCase().slice(0,600)]);
          }
          if(out.length==0){
            var t2=document.body?document.body.innerText:'', g=new RegExp(re.source,'g'), mm;
            while((mm=g.exec(t2))){var x=parseInt(mm[1].replace(/[^\d]/g,''));if(x>5000&&x<10000000)out.push([x,null,null,'']);}
          }
          return JSON.stringify(out);})()"""

        data class Row(val ppm: Double, val area: Double?, val rooms: Int?, val text: String)

        fun parse(raw: String): List<Row> = runCatching {
            val arr = org.json.JSONArray(org.json.JSONTokener(raw).nextValue() as String)
            (0 until arr.length()).map { k ->
                val a = arr.getJSONArray(k)
                Row(a.getDouble(0), if (a.isNull(1)) null else a.getDouble(1), if (a.isNull(2)) null else a.getInt(2), a.optString(3, ""))
            }
        }.getOrDefault(emptyList())

        /** Основа названия без окончаний: «самара» → «самар», ловит «Самаре», «Самарская». */
        fun stem(w: String): String = w.lowercase().trim().let { if (it.length > 5) it.dropLast(2) else it }

        /** Только объявления из вашего города/улицы (по тексту карточки). Если в карточках адреса нет — как есть. */
        fun local(rows: List<Row>, city: String?, street: String?): Pair<List<Row>, Boolean> {
            val keys = listOfNotNull(city?.takeIf { it.length >= 3 }?.let(::stem), street?.takeIf { it.length >= 4 }?.let(::stem))
            if (keys.isEmpty()) return rows to true
            val withText = rows.filter { it.text.isNotBlank() }
            if (withText.isEmpty()) return rows to true
            val ok = withText.filter { r -> keys.any { r.text.contains(it) } }
            return ok to (ok.size >= 3)
        }

        /** Похожие квартиры: те же комнаты и площадь ±25%; если мало — шире; если совсем мало — все. */
        fun pick(rows: List<Triple<Double, Double?, Int?>>, area: Double?, rooms: Int?): Pair<List<Double>, String> {
            fun sel(tol: Double, sameRooms: Boolean) = rows.filter { (_, a, r) ->
                (area == null || (a != null && kotlin.math.abs(a / area - 1) <= tol)) &&
                    (!sameRooms || rooms == null || r == rooms)
            }.map { it.first }
            val tries = listOf(
                Triple(0.25, true, "те же комнаты, площадь ±25%"),
                Triple(0.40, true, "те же комнаты, площадь ±40%"),
                Triple(0.40, false, "площадь ±40%"),
            )
            if (area != null || rooms != null) for ((tol, same, label) in tries) {
                val r = sel(tol, same); if (r.size >= 3) return r to label
            }
            return rows.map { it.first } to "все объявления на странице"
        }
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
                val area = intent.getDoubleExtra("area", -1.0).takeIf { it > 0 }
                val rooms = intent.getIntExtra("rooms", -1).takeIf { it >= 0 }
                val rows = parse(raw).map { Triple(it.ppm, it.area, it.rooms) }
                val (picked, how) = pick(rows, area, rooms)
                val nums = picked.sorted()
                if (nums.size < 2) {
                    Toast.makeText(this, "На странице не видно цен за м². Откройте список объявлений и прокрутите.", Toast.LENGTH_LONG).show()
                    return@evaluateJavascript
                }
                // отрезаем крайние 10% — дорогие пентхаусы и ошибки в объявлениях
                val cut = (nums.size * 0.1).toInt()
                val core = nums.subList(cut, nums.size - cut).ifEmpty { nums }
                val median = core[core.size / 2]
                val note = "$source, ${nums.size} из ${rows.size} объявл. ($how), " + SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())
                Store.edit(this) { d ->
                    d.copy(properties = d.properties.map { p ->
                        if (p.id != id) p else p.copy(ppm = p.ppm + Point(System.currentTimeMillis(), median), ppmNote = note, error = null)
                    })
                }
                Toast.makeText(this, "Сохранено: " + String.format(Locale.GERMANY, "%,.0f", median) + " за м² (по ${nums.size} объявлениям)", Toast.LENGTH_LONG).show()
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
