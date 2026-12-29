@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package prueba

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup

class Fabrica : SourceFactory {
    override fun createSources(): List<Source> = (1..3).map { Prueba((BuildConfig.GRUPO - 1) * 3 + it) }
}

class Prueba(private val n: Int) : HttpSource() {
    override val name = "Prueba %02d".format(n)
    override val lang = "es"
    override val baseUrl = "http://10.0.2.2:8000/f$n"
    override val supportsLatest = false

    private fun doc(r: Response) = r.use { Jsoup.parse(it.body.string(), baseUrl) }
    private fun lista(r: Response) = MangasPage(
        doc(r).select("div.m").map { d ->
            SManga.create().apply {
                url = d.selectFirst("a")!!.attr("href"); title = d.selectFirst("h3")!!.text(); thumbnail_url = d.selectFirst("img")!!.attr("abs:src")
            }
        },
        false,
    )

    override fun popularMangaRequest(page: Int): Request = GET("$baseUrl/lista", headers)
    override fun popularMangaParse(response: Response) = lista(response)
    override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request = GET("$baseUrl/buscar?q=" + java.net.URLEncoder.encode(query, "UTF-8"), headers)
    override fun searchMangaParse(response: Response) = lista(response)
    override fun mangaDetailsParse(response: Response) = doc(response).let { d ->
        SManga.create().apply {
            title = d.selectFirst("h1")!!.text(); author = "Autora de prueba"; description = d.selectFirst("p")!!.text(); genre = "Acción"
            status = SManga.ONGOING; thumbnail_url = d.selectFirst("img")!!.attr("abs:src")
        }
    }
    override fun chapterListParse(response: Response) = doc(response).select("li a").map { a ->
        SChapter.create().apply { url = a.attr("href"); name = a.text() }
    }
    override fun pageListParse(response: Response) = doc(response).select("img").mapIndexed { i, e -> Page(i, "", e.attr("abs:src")) }
    override fun getFilterList() = FilterList()
}
