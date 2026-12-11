package com.viralstudio.ai.factory

import android.content.Context
import com.viralstudio.ai.generator.GeminiScriptProvider
import com.viralstudio.ai.generator.GeminiText
import com.viralstudio.ai.generator.GeminiTextModel
import com.viralstudio.ai.generator.QuotaBudget
import com.viralstudio.ai.generator.RemoteModelException
import com.viralstudio.ai.narrative.story.SkillLibrary
import com.viralstudio.ai.voice.GeminiHttp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Ajustes del guionista Gemini (sin secretos: la conexión es la de Voz › Gemini). La
 * autorización para enviar la IDEA y el guion a Google es distinta de la de la voz.
 *
 * El contador diario es local y prudente: la API no informa la cuota restante en cada respuesta.
 * Se reinicia a medianoche del Pacífico, como la cuota gratuita de Google.
 */
class GeminiScriptSettings(context: Context) : QuotaBudget {
    private val p = context.getSharedPreferences("script_gemini", Context.MODE_PRIVATE)
    /** Autorización explícita para enviar la idea, el contexto de la skill y el guion a Google. */
    var consent: Boolean get() = p.getBoolean("consent", false); set(v) = p.edit().putBoolean("consent", v).apply()
    /** Modelo de GUION (independiente del de voz). Un modelo retirado pasa a su sustituto. */
    var model: String
        get() { val m = p.getString("model", GeminiText.DEFAULT_MODEL)!!; return com.viralstudio.ai.generator.AiModels.migrate(m, com.viralstudio.ai.generator.AiModels.Task.SCRIPT)?.also { model = it } ?: m }
        set(v) = p.edit().putString("model", v.trim()).apply()
    /** Búsqueda de Google para respaldar datos (desactivada por defecto: su cuota gratuita es incierta). */
    var grounding: Boolean get() = p.getBoolean("grounding", false); set(v) = p.edit().putBoolean("grounding", v).apply()
    /** Ahorro de solicitudes (por defecto): una sola solicitud por guion, con la idea incluida. */
    var oneRequest: Boolean get() = p.getBoolean("one_request", true); set(v) = p.edit().putBoolean("one_request", v).apply()
    var dailyLimit: Int get() = p.getInt("limit", 20); set(v) = p.edit().putInt("limit", v.coerceIn(1, 1000)).apply()
    var total: Int get() = p.getInt("total", 0); private set(v) = p.edit().putInt("total", v).apply()
    /** Modelos de texto que informó el servicio (separados por saltos de línea). */
    var knownModels: List<String> get() = p.getString("models", "")!!.lines().filter { it.isNotBlank() }; set(v) = p.edit().putString("models", v.joinToString("\n")).apply()

    override val limit get() = dailyLimit

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("America/Los_Angeles") }.format(Date())

    private fun roll() { if (p.getString("day", "") != today()) p.edit().putString("day", today()).putInt("used", 0).apply() }

    @Synchronized override fun used(): Int { roll(); return p.getInt("used", 0) }

    @Synchronized override fun tryAcquire(): Boolean {
        roll()
        val u = p.getInt("used", 0)
        if (u >= dailyLimit) return false
        p.edit().putInt("used", u + 1).apply()
        total += 1
        return true
    }
}

/** Construye los proveedores de guion y carga la biblioteca de skills una sola vez. */
object ScriptEngines {
    @Volatile private var lib: SkillLibrary? = null

    fun library(context: Context): SkillLibrary = lib ?: synchronized(this) {
        lib ?: SkillLibrary.load { path -> runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrNull() }.also { lib = it }
    }

    /** null = Gemini listo para guiones; si no, qué falta (con su tipo, para no confundir una clave que falta con una cuota). */
    fun geminiIssue(context: Context): Pair<String, RemoteModelException.Kind>? {
        val s = GeminiScriptSettings(context)
        if (!s.consent) return "Falta tu autorización para enviar la idea y el guion a Google (Crear › Guion › Gemini)." to RemoteModelException.Kind.CONSENT
        val http = GeminiHttp(context)
        http.connectionProblem()?.let { return it to RemoteModelException.Kind.AUTH }
        if (s.used() >= s.dailyLimit) return "Se alcanzó tu límite diario de ${s.dailyLimit} peticiones de guion a Gemini (se reinicia a medianoche, hora del Pacífico)." to RemoteModelException.Kind.QUOTA
        val st = http.ledger.status(s.model, http::localTime)
        if (!st.usable) return "Guion · ${com.viralstudio.ai.generator.AiModels.label(s.model)}: ${st.label}." to
            (if (st is com.viralstudio.ai.generator.UsageLedger.Status.Blocked) RemoteModelException.Kind.AUTH else RemoteModelException.Kind.QUOTA)
        return null
    }

    fun geminiProblem(context: Context): String? = geminiIssue(context)?.first

    fun gemini(context: Context): GeminiScriptProvider {
        geminiIssue(context)?.let { (m, k) -> throw RemoteModelException(m, k) }
        val s = GeminiScriptSettings(context)
        return GeminiScriptProvider(GeminiTextModel(GeminiHttp(context).textTransport(), s.model, s, s.grounding, oneRequest = s.oneRequest), library(context))
    }

    /** Modelos de texto disponibles para la conexión configurada (no consume cuota de generación). */
    fun listModels(context: Context): List<Pair<String, String>> {
        val t = GeminiHttp(context).textTransport()
        val out = ArrayList<Pair<String, String>>()
        var token: String? = null
        repeat(5) {
            val r = t.get("/v1beta/models?pageSize=100" + (token?.let { "&pageToken=$it" } ?: ""), 30_000)
            out += GeminiText.parseModels(r)
            token = GeminiText.nextPageToken(r) ?: return out.distinctBy { it.first }
        }
        return out.distinctBy { it.first }
    }
}
