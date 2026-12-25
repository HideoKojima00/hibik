package br.fontes.hibiki

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaPlayer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.*
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val pasta by lazy {
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Hibiki")
    }
    private lateinit var status: TextView
    private lateinit var musicas: LinearLayout
    private val botoes = mutableListOf<Button>()
    private var tocador: MediaPlayer? = null

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        if (Build.VERSION.SDK_INT < 30)
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)

        val tela = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        fun <T : android.view.View> por(v: T): T { tela.addView(v); return v }
        fun texto(t: String) = por(TextView(this).apply { text = t; setTextColor(Color.rgb(230, 231, 240)); setPadding(0, 16, 0, 8) })
        fun botao(t: String, acao: () -> Unit) = por(Button(this).apply { text = t; setOnClickListener { acao() }; botoes.add(this) })
        fun escolha(vararg itens: String) = por(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, itens)
        })

        por(ImageView(this).apply { setImageResource(R.drawable.banner); adjustViewBounds = true })
        texto("Link do áudio ou vídeo")
        val link = por(EditText(this).apply { setSingleLine() })
        val foto = ImageView(this).apply { adjustViewBounds = true; maxHeight = 400 }
        lateinit var info: TextView
        botao("Ver prévia") {
            val url = link.text.toString().trim()
            tarefa("Carregando a prévia...") {
                val v = YoutubeDL.getInstance().getInfo(url)
                val imagem = runCatching { URL(v.thumbnail).openStream().use(BitmapFactory::decodeStream) }.getOrNull()
                runOnUiThread {
                    foto.setImageBitmap(imagem)
                    info.text = "${v.title}\nDuração: ${v.duration / 60}:${"%02d".format(v.duration % 60)}"
                }
                "Prévia carregada."
            }
        }
        por(foto)
        info = texto("")
        val formato = escolha("Áudio MP3", "Áudio M4A", "Áudio WAV", "Vídeo 480p", "Vídeo 720p", "Vídeo 1080p")
        botao("Baixar") {
            val url = link.text.toString().trim()
            val opcao = formato.selectedItem.toString()
            tarefa("Baixando...") { baixar(url, opcao); runOnUiThread { listar() }; "Salvo em Download/Hibiki." }
        }
        botao("⟳ Atualizar baixador") {
            tarefa("Atualizando...") {
                YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.STABLE)
                "Baixador atualizado."
            }
        }
        status = texto("Preparando...")
        texto("Playlist (toque para ouvir)")
        por(Button(this).apply { text = "Parar música"; setOnClickListener { parar() } })
        musicas = por(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL })

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.rgb(12, 13, 18)); addView(tela) })
        listar()
        tarefa("Preparando...") {
            YoutubeDL.getInstance().init(applicationContext)
            FFmpeg.getInstance().init(applicationContext)
            "Pronto para baixar."
        }
    }

    // roda fora da tela, para o app não travar; um trabalho por vez
    private fun tarefa(aviso: String, trabalho: () -> String) {
        status.text = aviso
        botoes.forEach { it.isEnabled = false }
        thread {
            val fim = try { trabalho() } catch (e: Exception) {
                if (e.message.orEmpty().contains("not a bot")) "O YouTube recusou o download. Tente mais tarde."
                else "Erro: ${e.message.orEmpty().takeLast(200)}"
            }
            runOnUiThread { status.text = fim; botoes.forEach { it.isEnabled = true } }
        }
    }

    private fun baixar(url: String, opcao: String) {
        require(url.startsWith("http")) { "Cole um link primeiro." }
        pasta.mkdirs()
        val pedido = YoutubeDLRequest(url)
        pedido.addOption("--no-playlist")
        pedido.addOption("--no-mtime")
        pedido.addOption("-o", "${pasta.absolutePath}/%(title).80s [%(id)s].%(ext)s")
        val valor = opcao.substringAfter(" ")
        if (opcao.startsWith("Áudio")) {
            pedido.addOption("-x")
            pedido.addOption("--audio-format", valor.lowercase())
            pedido.addOption("--audio-quality", "192K")
        } else {
            val altura = valor.dropLast(1)
            pedido.addOption("-f", "bv*[height<=$altura][ext=mp4]+ba[ext=m4a]/b[height<=$altura]")
            pedido.addOption("--merge-output-format", "mp4")
        }
        YoutubeDL.getInstance().execute(pedido) { p, _, _ ->
            if (p >= 0) runOnUiThread { status.text = "Baixando... ${p.toInt()}%" }
        }
        MediaScannerConnection.scanFile(this, pasta.listFiles()?.map { it.path }?.toTypedArray() ?: arrayOf(), null, null)
    }

    private fun listar() {
        musicas.removeAllViews()
        pasta.listFiles()?.filter { it.extension in listOf("mp3", "m4a", "wav") }?.sortedBy { it.name }?.forEach { f ->
            musicas.addView(Button(this).apply { text = f.nameWithoutExtension; setOnClickListener { tocar(f) } })
        }
    }

    private fun tocar(arquivo: File) {
        parar()
        try {
            tocador = MediaPlayer().apply { setDataSource(arquivo.path); prepare(); start() }
            status.text = "Tocando: ${arquivo.nameWithoutExtension}"
        } catch (e: Exception) { status.text = "Não consegui tocar este arquivo." }
    }

    private fun parar() { tocador?.release(); tocador = null }

    override fun onDestroy() { parar(); super.onDestroy() }
}
