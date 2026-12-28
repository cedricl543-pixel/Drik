package fr.geopolitique.app

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

/** Un article d'actualité géopolitique. */
data class Article(
    val titre: String,
    val lien: String,
    val resume: String,
    val source: String,
    val region: String,
    val dateMillis: Long,
)

/** Un flux RSS public (sans clé API), rattaché à une région. */
data class Flux(val source: String, val region: String, val url: String)

object Sources {
    // Flux publics en français. Les flux régionaux du Monde donnent le filtre par région ;
    // France 24 et RFI complètent avec l'actualité mondiale générale.
    val flux: List<Flux> = listOf(
        Flux("Le Monde", "Europe", "https://www.lemonde.fr/europe/rss_full.xml"),
        Flux("Le Monde", "Moyen-Orient", "https://www.lemonde.fr/proche-orient/rss_full.xml"),
        Flux("Le Monde", "Amériques", "https://www.lemonde.fr/ameriques/rss_full.xml"),
        Flux("Le Monde", "Afrique", "https://www.lemonde.fr/afrique/rss_full.xml"),
        Flux("Le Monde", "Asie-Pacifique", "https://www.lemonde.fr/asie-pacifique/rss_full.xml"),
        Flux("Le Monde", "Monde", "https://www.lemonde.fr/international/rss_full.xml"),
        Flux("France 24", "Monde", "https://www.france24.com/fr/rss"),
        Flux("RFI", "Monde", "https://www.rfi.fr/fr/rss"),
    )

    val regions: List<String> =
        listOf("Tout", "Europe", "Moyen-Orient", "Amériques", "Afrique", "Asie-Pacifique", "Monde")
}

object Rss {

    /** Récupère tous les flux ; un flux en échec est simplement ignoré. À appeler hors du fil UI. */
    fun recupererTout(): List<Article> {
        val articles = mutableListOf<Article>()
        for (flux in Sources.flux) {
            try {
                articles += recuperer(flux)
            } catch (e: Exception) {
                // Source momentanément indisponible : on continue avec les autres.
            }
        }
        // Déduplication par lien, tri du plus récent au plus ancien.
        return articles
            .distinctBy { it.lien.ifBlank { it.titre } }
            .sortedByDescending { it.dateMillis }
    }

    private fun recuperer(flux: Flux): List<Article> {
        val connexion = (URL(flux.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "GeopolitiqueAndroid/1.0")
            setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
        }
        connexion.inputStream.use { entree ->
            val parseur = Xml.newPullParser()
            parseur.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parseur.setInput(entree, null)
            return analyser(parseur, flux)
        }
    }

    private fun analyser(parseur: XmlPullParser, flux: Flux): List<Article> {
        val articles = mutableListOf<Article>()
        var dansItem = false
        var titre = ""
        var lien = ""
        var description = ""
        var date = ""
        var balise = ""

        var evenement = parseur.eventType
        while (evenement != XmlPullParser.END_DOCUMENT) {
            when (evenement) {
                XmlPullParser.START_TAG -> {
                    balise = parseur.name ?: ""
                    if (balise == "item") {
                        dansItem = true
                        titre = ""; lien = ""; description = ""; date = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    if (dansItem) {
                        val texte = parseur.text ?: ""
                        when (balise) {
                            "title" -> titre += texte
                            "link" -> lien += texte
                            "description" -> description += texte
                            "pubDate" -> date += texte
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parseur.name == "item" && dansItem) {
                        dansItem = false
                        if (titre.isNotBlank()) {
                            articles += Article(
                                titre = nettoyer(titre),
                                lien = lien.trim(),
                                resume = nettoyer(description),
                                source = flux.source,
                                region = flux.region,
                                dateMillis = analyserDate(date.trim()),
                            )
                        }
                    }
                    balise = ""
                }
            }
            evenement = parseur.next()
        }
        return articles
    }

    /** Retire les balises HTML et décode les entités les plus courantes. */
    private fun nettoyer(texte: String): String =
        texte.replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** Dates RSS au format RFC 822, ex. « Mon, 28 Dec 2026 20:00:00 +0100 ». */
    private fun analyserDate(date: String): Long {
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm Z",
        )
        for (format in formats) {
            try {
                return SimpleDateFormat(format, Locale.US).parse(date)?.time ?: 0L
            } catch (e: Exception) {
                // On essaie le format suivant.
            }
        }
        return 0L
    }
}
