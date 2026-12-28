package fr.geopolitique.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Écran unique : actualités géopolitiques du jour, filtrables par région.
 * Les flux sont récupérés à chaque ouverture et via le bouton « Actualiser ».
 */
class MainActivity : Activity() {

    private val executeur = Executors.newSingleThreadExecutor()
    private lateinit var liste: ListView
    private lateinit var progression: ProgressBar
    private lateinit var statut: TextView
    private lateinit var adaptateur: ArticleAdapter

    private var tousLesArticles: List<Article> = emptyList()
    private var regionChoisie: String = "Tout"
    private val boutonsRegion = mutableMapOf<String, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        construireInterface()
        demanderPermissionNotifications()
        DailyWorker.planifier(this)
        actualiser()
    }

    override fun onDestroy() {
        executeur.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- interface

    private fun construireInterface() {
        val racine = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COULEUR_FOND)
            setPadding(dp(16), dp(16), dp(16), dp(8))
        }

        val titre = TextView(this).apply {
            text = "Géopolitique"
            textSize = 28f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        racine.addView(titre)

        val sousTitre = TextView(this).apply {
            text = "L'actualité mondiale du jour — Le Monde, France 24, RFI"
            textSize = 14f
            setTextColor(COULEUR_TEXTE_SECONDAIRE)
            setPadding(0, dp(4), 0, dp(12))
        }
        racine.addView(sousTitre)

        val boutonActualiser = Button(this).apply {
            text = "Actualiser"
            setOnClickListener { actualiser() }
        }
        racine.addView(
            boutonActualiser,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        // Filtres par région, défilables horizontalement.
        val barreRegions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(6))
        }
        for (region in Sources.regions) {
            val bouton = Button(this).apply {
                text = region
                textSize = 13f
                setOnClickListener {
                    regionChoisie = region
                    majBoutonsRegion()
                    afficherArticles()
                }
            }
            boutonsRegion[region] = bouton
            barreRegions.addView(
                bouton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(8) },
            )
        }
        racine.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(barreRegions)
        })
        majBoutonsRegion()

        statut = TextView(this).apply {
            textSize = 13f
            setTextColor(COULEUR_TEXTE_SECONDAIRE)
            setPadding(0, dp(6), 0, dp(6))
        }
        racine.addView(statut)

        progression = ProgressBar(this).apply { visibility = View.GONE }
        racine.addView(
            progression,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )

        adaptateur = ArticleAdapter()
        liste = ListView(this).apply {
            adapter = adaptateur
            divider = null
            setOnItemClickListener { _, _, position, _ ->
                val article = adaptateur.getItem(position)
                if (article != null && article.lien.isNotBlank()) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.lien)))
                    } catch (e: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "Impossible d'ouvrir l'article.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
        racine.addView(
            liste,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )

        setContentView(racine)
    }

    private fun majBoutonsRegion() {
        for ((region, bouton) in boutonsRegion) {
            val actif = region == regionChoisie
            bouton.setBackgroundColor(if (actif) COULEUR_ACCENT else COULEUR_CARTE)
            bouton.setTextColor(if (actif) COULEUR_FOND else Color.WHITE)
        }
    }

    // ------------------------------------------------------------------ données

    private fun actualiser() {
        progression.visibility = View.VISIBLE
        statut.text = "Récupération des actualités…"
        executeur.execute {
            val articles = Rss.recupererTout()
            runOnUiThread {
                progression.visibility = View.GONE
                if (articles.isEmpty()) {
                    statut.text =
                        "Aucune actualité récupérée. Vérifie ta connexion puis appuie sur « Actualiser »."
                } else {
                    tousLesArticles = articles
                    val heure = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date())
                    statut.text = "${articles.size} articles — mis à jour à $heure"
                    afficherArticles()
                }
            }
        }
    }

    private fun afficherArticles() {
        val filtres = if (regionChoisie == "Tout") {
            tousLesArticles
        } else {
            tousLesArticles.filter { it.region == regionChoisie }
        }
        adaptateur.clear()
        adaptateur.addAll(filtres)
        adaptateur.notifyDataSetChanged()
        if (filtres.isEmpty() && tousLesArticles.isNotEmpty()) {
            statut.text = "Aucun article pour « $regionChoisie » pour le moment."
        }
    }

    private fun demanderPermissionNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    private fun dp(valeur: Int): Int = (valeur * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------- liste/carte

    private inner class ArticleAdapter : ArrayAdapter<Article>(
        this@MainActivity,
        android.R.layout.simple_list_item_1,
        mutableListOf(),
    ) {
        override fun getView(position: Int, vueRecyclee: View?, parent: ViewGroup): View {
            val article = getItem(position)!!
            val carte = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(COULEUR_CARTE)
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }

            val meta = TextView(context).apply {
                val date = if (article.dateMillis > 0) {
                    SimpleDateFormat("d MMM, HH:mm", Locale.FRANCE)
                        .format(Date(article.dateMillis))
                } else {
                    ""
                }
                text = listOf(article.region, article.source, date)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                textSize = 12f
                setTextColor(COULEUR_ACCENT)
            }
            carte.addView(meta)

            val titreArticle = TextView(context).apply {
                text = article.titre
                textSize = 17f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(4), 0, 0)
            }
            carte.addView(titreArticle)

            if (article.resume.isNotBlank()) {
                val resume = TextView(context).apply {
                    text = article.resume
                    textSize = 14f
                    setTextColor(COULEUR_TEXTE_SECONDAIRE)
                    maxLines = 3
                    setPadding(0, dp(4), 0, 0)
                }
                carte.addView(resume)
            }

            // Marge entre les cartes.
            val conteneur = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(10))
                addView(carte)
            }
            return conteneur
        }
    }

    companion object {
        private val COULEUR_FOND = Color.parseColor("#0F172A")
        private val COULEUR_CARTE = Color.parseColor("#1E293B")
        private val COULEUR_ACCENT = Color.parseColor("#38BDF8")
        private val COULEUR_TEXTE_SECONDAIRE = Color.parseColor("#94A3B8")
    }
}
