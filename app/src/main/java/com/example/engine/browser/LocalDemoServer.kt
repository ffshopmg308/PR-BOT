package com.example.engine.browser

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket

/**
 * Embedded local demonstration site (127.0.0.1) replicating the pr.social task states
 * and target profile flow so PR Bot can be tested end-to-end in real browsers without
 * touching third-party social platforms.
 */
class LocalDemoServer {

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var port: Int = 0
        private set

    val isRunning: Boolean get() = serverSocket != null && serverSocket?.isClosed == false

    fun baseUrl(): String = if (port > 0) "http://127.0.0.1:$port" else "http://127.0.0.1:8765"

    fun start(scope: CoroutineScope): Int {
        if (isRunning) return port
        val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        port = socket.localPort

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    launch(Dispatchers.IO) {
                        client.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                            val requestLine = reader.readLine().orEmpty()
                            val path = requestLine.split(" ").getOrNull(1) ?: "/"
                            val html = buildDemoHtml(path)
                            val bodyBytes = html.toByteArray(Charsets.UTF_8)
                            val writer = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
                            writer.write("HTTP/1.1 200 OK\r\n")
                            writer.write("Content-Type: text/html; charset=utf-8\r\n")
                            writer.write("Content-Length: ${bodyBytes.size}\r\n")
                            writer.write("Connection: close\r\n\r\n")
                            writer.flush()
                            s.getOutputStream().write(bodyBytes)
                            s.getOutputStream().flush()
                        }
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
        return port
    }

    fun stop() {
        acceptJob?.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        port = 0
    }

    private fun buildDemoHtml(path: String): String {
        return when {
            path.startsWith("/profile/") -> {
                val handle = path.removePrefix("/profile/").substringBefore("?").ifBlank { "camerndlaz" }
                val already = path.contains("followed=1")
                val unavailable = path.contains("missing=1")
                if (unavailable) {
                    """
                    <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                    <title>Profil introuvable - Démo PR Bot</title>
                    <style>body{background:#0b0e14;color:#f8fafc;font-family:sans-serif;padding:24px}</style></head>
                    <body><h2>Page introuvable</h2><p>Cette page n'est pas disponible pour @$handle.</p>
                    <a href="/tasks">Retour aux tâches</a></body></html>
                    """.trimIndent()
                } else {
                    val btnLabel = if (already) "Abonné ⌄" else "S’abonner"
                    val btnBg = if (already) "#262626" else "#3B5BFF"
                    """
                    <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                    <title>@$handle - Profil Démo</title>
                    <style>
                      body{background:#0B0E14;color:#F8FAFC;font-family:sans-serif;margin:0;padding:20px}
                      .row{display:flex;gap:10px;margin:16px 0}
                      button{border:none;border-radius:10px;padding:12px 20px;font-weight:700;color:#fff;cursor:pointer}
                      #followBtn{background:$btnBg;flex:1}
                      .msg{background:#262626;flex:1}
                      .suggest{margin-top:28px;border-top:1px solid #1E293B;padding-top:16px}
                      .card{background:#151921;padding:12px;border-radius:12px;margin-top:10px;display:flex;justify-content:space-between;align-items:center}
                      .sbtn{background:#3B5BFF;padding:8px 14px;border-radius:8px;color:#fff}
                    </style></head>
                    <body>
                      <h2>$handle</h2>
                      <p>8 publications · 2 k abonnés · 10 abonnements</p>
                      <p>Environnement de démonstration locale contrôlé par PR Bot.</p>
                      <div class="row">
                        <button id="followBtn" onclick="toggleFollow()">$btnLabel</button>
                        <button class="msg">Envoyer un message</button>
                      </div>
                      <div class="suggest">
                        <h3>Comptes à découvrir</h3>
                        <div class="card"><span>nikingu_</span><button class="sbtn">S’abonner</button></div>
                        <div class="card"><span>lawjeffory</span><button class="sbtn">S’abonner</button></div>
                      </div>
                      <script>
                        let followed = ${already};
                        function toggleFollow(){
                          followed = !followed;
                          const b = document.getElementById('followBtn');
                          b.textContent = followed ? 'Abonné ⌄' : 'S’abonner';
                          b.style.background = followed ? '#262626' : '#3B5BFF';
                        }
                      </script>
                    </body></html>
                    """.trimIndent()
                }
            }

            else -> {
                """
                <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>PR Bot — Site de Démonstration Local</title>
                <style>
                  body{background:#0B0E14;color:#F8FAFC;font-family:sans-serif;margin:0;padding:18px;max-width:520px;margin-inline:auto}
                  .hdr{display:flex;justify-content:space-between;align-items:center;margin-bottom:16px}
                  .pill{background:#151921;border:1px solid #262E3D;padding:6px 12px;border-radius:99px;font-weight:700}
                  .card{background:#151921;border:1px solid #222938;border-radius:16px;padding:14px;margin-bottom:12px}
                  .cta{background:#EA580C;color:#fff;border:none;border-radius:12px;padding:12px 16px;font-weight:700;width:100%;cursor:pointer;margin-top:10px}
                  .cta.disabled{background:#22252C;color:#94A3B8}
                  .warn{background:#3A280A;border:1px solid #92400E;border-radius:12px;padding:12px;margin-top:10px;color:#FCD34D}
                  .badge{background:#78350F;color:#FBBF24;padding:3px 8px;border-radius:8px;font-size:12px;font-weight:700}
                </style></head>
                <body>
                  <div class="hdr">
                    <div><strong>PR</strong> · Tâches (Démo locale)</div>
                    <div class="pill" id="balance">$0.31</div>
                  </div>
                  <div class="card">
                    <div><strong>Abonnement sur Instagram</strong> · <span id="handle">@camerndlaz</span></div>
                    <div style="color:#94A3B8;font-size:13px;margin-top:4px">places : <span id="places">1,968</span> · $0.002</div>
                    <div id="statusArea" style="margin-top:10px"></div>
                    <button id="mainBtn" class="cta" onclick="handleMain()">Commencer · $0.002</button>
                  </div>
                  <div class="card">
                    <div><strong>Tests de variantes rapides</strong></div>
                    <button class="cta" style="background:#1E293B" onclick="simulateCountdown()">Simuler "Commencer dans 2s"</button>
                    <button class="cta" style="background:#1E293B" onclick="simulateTaken()">Simuler "Toutes les places sont prises"</button>
                    <button class="cta" style="background:#1E293B" onclick="simulateLimit()">Simuler "Limite horaire atteinte: 50."</button>
                    <a href="/profile/camerndlaz" style="display:block;color:#38BDF8;margin-top:12px">Ouvrir profil démo @camerndlaz (Non abonné)</a>
                    <a href="/profile/camerndlaz?followed=1" style="display:block;color:#38BDF8;margin-top:8px">Ouvrir profil démo @camerndlaz (Déjà abonné)</a>
                    <a href="/profile/inexistant?missing=1" style="display:block;color:#F87171;margin-top:8px">Ouvrir profil démo introuvable</a>
                  </div>
                  <script>
                    let step = 0;
                    function handleMain(){
                      const btn = document.getElementById('mainBtn');
                      const area = document.getElementById('statusArea');
                      if(step === 0){
                        step = 1;
                        area.innerHTML = '<span class="badge">En cours</span> · Tâche commencée';
                        btn.textContent = 'Vérifier mon abonnement';
                        btn.className = 'cta';
                      } else if(step === 1){
                        btn.textContent = 'Vérification...';
                        btn.className = 'cta disabled';
                        setTimeout(()=>{
                          step = 0;
                          area.innerHTML = '<span style="color:#4ADE80">Tâche confirmée !</span>';
                          document.getElementById('balance').textContent = '$0.312';
                          btn.textContent = 'Commencer · $0.002';
                          btn.className = 'cta';
                        }, 900);
                      }
                    }
                    function simulateCountdown(){
                      const btn = document.getElementById('mainBtn');
                      btn.textContent = 'Commencer dans 2s';
                      btn.className = 'cta disabled';
                      setTimeout(()=>{ btn.textContent = 'Commencer · $0.002'; btn.className = 'cta'; }, 2000);
                    }
                    function simulateTaken(){
                      document.getElementById('statusArea').innerHTML = '<div class="warn"><strong>Toutes les places sont prises</strong><br>Quelqu’un vient de prendre la dernière place.</div>';
                      document.getElementById('mainBtn').textContent = 'Tâche suivante →';
                    }
                    function simulateLimit(){
                      document.getElementById('statusArea').innerHTML = '<div class="warn"><strong>Une pause pour protéger vos comptes</strong><br>Limite horaire atteinte: 50. · 17 min</div>';
                      document.getElementById('mainBtn').textContent = 'En pause';
                      document.getElementById('mainBtn').className = 'cta disabled';
                    }
                  </script>
                </body></html>
                """.trimIndent()
            }
        }
    }
}
