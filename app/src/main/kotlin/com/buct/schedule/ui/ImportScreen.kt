package com.buct.schedule.ui

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.buct.schedule.MainViewModel
import com.buct.schedule.ImportDraft
import com.buct.schedule.network.ZfApiClient
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)?,
) {
    val draft by vm.importDraft.collectAsStateWithLifecycle()
    val busy by vm.importBusy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(0) }

    val context = LocalContext.current
    var handledDraft by remember { mutableStateOf<ImportDraft?>(null) }
    LaunchedEffect(draft) {
        val currentDraft = draft
        if (currentDraft != null && handledDraft !== currentDraft) {
            handledDraft = currentDraft
            showStartMondayPicker(context, currentDraft, vm)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("导入课表") },
                navigationIcon = {
                    if (onBack != null) {
                        TextButton(onClick = onBack) { Text("返回") }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                FilterChip(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    label = { Text("网页授权导入") },
                    modifier = Modifier.padding(end = 8.dp),
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    label = { Text("账号直连导入") },
                )
            }

            message?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (mode == 0) {
                WebViewImportPane(vm)
            } else {
                DirectImportPane(vm = vm, busy = busy)
            }
        }
    }
}

// ---------------- 网页授权导入 ----------------

private const val CAS_BASE_URL = "https://experimental-auth-endpoint.buct.edu.cn/"
private const val CAS_SERVICE = "https%3A%2F%2Fjwglxt.buct.edu.cn%2Fsso%2Fjziotlogin"
private const val COURSE_PAGE_URL = ZfApiClient.DEFAULT_BASE_URL + ZfApiClient.KBCX_INDEX_PATH

/** WakeUp 同款统一身份认证链接；timestamp 每次动态生成，避免过期。 */
private fun casLoginUrl(): String =
    "$CAS_BASE_URL?timestamp=${System.currentTimeMillis()}&service=$CAS_SERVICE"

/** CAS 页面兜底：强制显示 iframe；若 iframe 已渲染但不显示，把登录表单搬到主页面。 */
private val FORCE_FRAME_JS = """
(function(){
  var hoisted = false;
  function fix(){
    try {
      var f = document.getElementById('iframeObj');
      if (!f) return;
      var src = f.getAttribute('src') || '';
      if (src.indexOf('login') === -1 && /Android|webOS|iPhone|iPad|Mobile/i.test(navigator.userAgent)) {
        f.setAttribute('src', 'normal/login-mobile.html?v=20250229');
        src = f.getAttribute('src') || '';
      }
      if (src.indexOf('login') > -1) {
        f.style.height = (window.innerHeight || 600) + 'px';
        f.style.width = '100%';
      }
      f.style.display = 'block';

      if (!hoisted) {
        try {
          var d = f.contentDocument;
          var app = d ? d.getElementById('app') : null;
          if (app && app.style.display !== 'none' && d.body.childNodes.length > 0) {
            var heads = d.querySelectorAll('link[rel="stylesheet"], style');
            for (var i = 0; i < heads.length; i++) {
              document.head.appendChild(heads[i].cloneNode(true));
            }
            while (d.body.firstChild) {
              document.body.appendChild(d.body.firstChild);
            }
            if (f.parentNode) { f.parentNode.removeChild(f); }
            hoisted = true;
            console.log('BUCT_HOIST_DONE');
          }
        } catch (e) { console.log('BUCT_HOIST_ERR:' + e.message); }
      }
      ensureVisible();
    } catch (e) {}
  }
  function ensureVisible(){
    try {
      var app = document.getElementById('app');
      if (app) {
        app.style.display = 'block';
        app.style.height = (window.innerHeight || 600) + 'px';
        app.style.minHeight = '100vh';
        app.style.overflow = 'auto';
      }
      document.documentElement.style.height = '100%';
      document.body.style.height = '100%';
      document.body.style.background = '#ffffff';
      document.body.style.color = '#000000';
    } catch (e) {}
  }
  fix();
  setInterval(fix, 2000);
})();
""".trimIndent()

private val CAPTURE_JS = """
(function(){
  if (window.__buctCaptureTimer) { clearInterval(window.__buctCaptureTimer); }
  var tries = 0;
  function stop(){ if(window.__buctCaptureTimer){ clearInterval(window.__buctCaptureTimer); window.__buctCaptureTimer = null; } }
  function collectTimes(){
    var text = (document.body && document.body.innerText) ? document.body.innerText : '';
    var re = /第\s*(\d{1,2})\s*节[^\d]{0,8}(\d{1,2}:\d{2})\s*[-~—至到]\s*(\d{1,2}:\d{2})/g;
    var out = [], m, seen = {};
    while ((m = re.exec(text)) !== null) {
      var sec = parseInt(m[1], 10);
      if (sec > 0 && sec <= 30 && !seen[sec]) { seen[sec] = 1; out.push({section: sec, start: m[2], end: m[3]}); }
    }
    return out;
  }
  function attempt(){
    tries++;
    if (tries > 300) { stop(); return; }
    var xnmEl = document.querySelector("select[name='xnm']") || document.querySelector("#xnm");
    var xqmEl = document.querySelector("select[name='xqm']") || document.querySelector("#xqm");
    if (!xnmEl || !xqmEl || !xnmEl.value || !xqmEl.value) { return; }
    var body = "xnm=" + encodeURIComponent(xnmEl.value) + "&xqm=" + encodeURIComponent(xqmEl.value);
    try {
      fetch("/jwglxt/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
        body: body
      }).then(function(r){ return r.text(); }).then(function(t){
        try {
          var j = JSON.parse(t);
          if (j && j.kbList) {
            var wrapper = { xnm: xnmEl.value, xqm: xqmEl.value, times: collectTimes(), payload: j };
            window.BuctImportBridge.onResult(JSON.stringify(wrapper));
            stop();
          }
        } catch (e) {}
      }).catch(function(){});
    } catch (e) {}
  }
  window.__buctCaptureTimer = setInterval(attempt, 2000);
  attempt();
})();
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewImportPane(vm: MainViewModel) {
    val context = LocalContext.current
    var loadError by remember { mutableStateOf<String?>(null) }
    var currentUrl by remember { mutableStateOf(COURSE_PAGE_URL) }
    var casUsername by remember { mutableStateOf("") }
    var casPassword by remember { mutableStateOf("") }
    var casStatus by remember { mutableStateOf("") }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }

    fun load(url: String) {
        currentUrl = url
        loadError = null
        casStatus = ""
        webViewHolder[0]?.loadUrl(url)
    }

    fun handleCasResponse(json: String) {
        val obj = runCatching { org.json.JSONObject(json) }.getOrNull()
        val error = obj?.optString("error").orEmpty()
        val code = obj?.optInt("code", -1) ?: -1
        val msg = obj?.optString("msg").orEmpty()
        casStatus = when {
            error.isNotBlank() -> "CAS 登录失败：$error"
            msg.isNotBlank() -> "CAS 返回：$msg（code=$code）"
            else -> "CAS 返回：$json".take(160)
        }
    }

    fun submitCasLogin() {
        val web = webViewHolder[0]
        if (web == null || casUsername.isBlank() || casPassword.isBlank()) {
            casStatus = "请输入学号和密码"
            return
        }
        val user = casUsername.trim().replace("\\", "\\\\").replace("'", "\\'")
        val pass = casPassword.replace("\\", "\\\\").replace("'", "\\'")
        casStatus = "正在提交登录…"
        web.evaluateJavascript(
            "(function(){" +
                "var u='" + user + "';var p='" + pass + "';" +
                "if(typeof sm2==='undefined'||typeof publicKey==='undefined'||!publicKey||!window.flowKey){" +
                "window.BuctImportBridge.onCasResponse(JSON.stringify({error:'CAS 页面脚本还没就绪，请等 2 秒后重试'}));return;}" +
                "try{var cipher=sm2.encrypt(p,publicKey);" +
                "fetch('/cas/username-password/login',{method:'POST',credentials:'include'," +
                "headers:{'Content-Type':'application/json'}," +
                "body:JSON.stringify({flowKey:window.flowKey,username:u,password:cipher})" +
                "}).then(function(r){return r.text();}).then(function(t){" +
                "try{var j=JSON.parse(t);" +
                "if(j.code===666666&&j.data&&j.data.service){window.location.href=j.data.service;}" +
                "else{window.BuctImportBridge.onCasResponse(t);}" +
                "}catch(e){window.BuctImportBridge.onCasResponse(t);}" +
                "}).catch(function(e){window.BuctImportBridge.onCasResponse(JSON.stringify({error:'NET:'+e.message}));});" +
                "}catch(e){window.BuctImportBridge.onCasResponse(JSON.stringify({error:'ERR:'+e.message}));}" +
                "})()",
            null,
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "默认打开课表页直链；如需统一身份认证登录，点「统一身份认证」。已允许网页明文跳转，" +
                "登录后打开「学期理论课表」页面，应用每 2 秒自动抓取一次课表。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Row(modifier = Modifier.padding(horizontal = 8.dp)) {
            OutlinedButton(onClick = { load(COURSE_PAGE_URL) }) { Text("课表页直链") }
            OutlinedButton(onClick = { load(casLoginUrl()) }) { Text("统一身份认证") }
            TextButton(onClick = { webViewHolder[0]?.reload() }) { Text("刷新") }
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                    }
                },
            ) { Text("浏览器打开") }
        }
        loadError?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (currentUrl.startsWith(CAS_BASE_URL)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    text = "CAS 快速登录（App 输入框，不依赖网页显示）",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                )
                OutlinedTextField(
                    value = casUsername,
                    onValueChange = { casUsername = it },
                    label = { Text("学号") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
                OutlinedTextField(
                    value = casPassword,
                    onValueChange = { casPassword = it },
                    label = { Text("统一身份认证密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                )
                Button(
                    onClick = { submitCasLogin() },
                    enabled = casUsername.isNotBlank() && casPassword.isNotBlank(),
                    modifier = Modifier.padding(top = 6.dp),
                ) { Text("登录并进入教务") }
                if (casStatus.isNotBlank()) {
                    Text(
                        text = casStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (casStatus.startsWith("CAS 登录失败") || casStatus.startsWith("CAS 返回")) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        AndroidView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.WHITE)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString?.let { ua ->
                        settings.userAgentString = ua.replace("; wv", "").replace("Version/4.0", "")
                    }
                    addJavascriptInterface(
                        ImportJsBridge(
                            onJson = vm::onWebJson,
                            onCasResponse = { response -> handleCasResponse(response) },
                        ),
                        "BuctImportBridge",
                    )
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            loadError = null
                            view?.evaluateJavascript(FORCE_FRAME_JS, null)
                            view?.evaluateJavascript(CAPTURE_JS, null)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                            error: android.webkit.WebResourceError?,
                        ) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true && error != null) {
                                loadError = "网页加载失败：${error.description}（错误码 ${error.errorCode}）"
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                            errorResponse: android.webkit.WebResourceResponse?,
                        ) {
                            super.onReceivedHttpError(view, request, errorResponse)
                            if (request?.isForMainFrame == true && errorResponse != null) {
                                loadError = "网页返回 HTTP ${errorResponse.statusCode} ${errorResponse.reasonPhrase}"
                            }
                        }
                    }
                    webViewHolder[0] = this
                    loadUrl(currentUrl)
                }
            },
            update = {},
        )
    }
}

private class ImportJsBridge(
    private val onJson: (String) -> Unit,
    private val onCasResponse: (String) -> Unit,
) {
    @JavascriptInterface
    fun onResult(json: String) {
        Handler(Looper.getMainLooper()).post { onJson(json) }
    }

    @JavascriptInterface
    fun onCasResponse(json: String) {
        Handler(Looper.getMainLooper()).post { onCasResponse(json) }
    }
}

private fun showStartMondayPicker(context: Context, draft: ImportDraft, vm: MainViewModel) {
    val today = LocalDate.now()
    val defaultMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val dialog = DatePickerDialog(
        context,
        { _, year, month, day ->
            vm.confirmDraft(LocalDate.of(year, month + 1, day))
        },
        defaultMonday.year,
        defaultMonday.monthValue - 1,
        defaultMonday.dayOfMonth,
    )
    dialog.setTitle("${draft.source}成功，请确认第 1 周周一")
    dialog.setMessage("已解析 ${draft.result.courses.size} 门课程。请选择本学期第 1 周周一对应的日期。")
    dialog.setOnCancelListener { vm.cancelDraft() }
    dialog.show()
}

// ---------------- 账号直连导入 ----------------

@Composable
private fun DirectImportPane(vm: MainViewModel, busy: Boolean) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val today = remember { LocalDate.now() }
    var xnm by rememberSaveable { mutableStateOf(defaultXnm(today)) }
    var xqm by rememberSaveable { mutableStateOf(defaultXqm(today)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("学号") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("教务系统密码") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        Row(modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(
                value = xnm,
                onValueChange = { xnm = it },
                label = { Text("学年 xnm") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )
            DropdownSelect(
                label = "学期 xqm",
                selectedLabel = xqmLabel(xqm),
                options = listOf("3", "12", "16"),
                labelOf = { xqmLabel(it) },
                onSelect = { xqm = it },
                modifier = Modifier.weight(1f),
            )
        }
        Button(
            onClick = { vm.directImport(username, password, xnm, xqm) },
            enabled = !busy && username.isNotBlank() && password.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                Text("  登录并导入中…")
            } else {
                Text("登录并导入")
            }
        }
        Text(
            text = "密码只在内存中用于本次登录，绝不落盘。若提示跳转到统一身份认证或需要验证码，请改用「网页授权导入」。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
internal fun <T> DropdownSelect(
    label: String,
    selectedLabel: String,
    options: List<T>,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (selectedLabel.isBlank()) label else selectedLabel)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(labelOf(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun defaultXnm(today: LocalDate): String =
    if (today.monthValue >= 9) today.year.toString() else (today.year - 1).toString()

private fun defaultXqm(today: LocalDate): String = if (today.monthValue >= 9) "3" else "12"

private fun xqmLabel(xqm: String): String = when (xqm) {
    "3" -> "第一学期"
    "12" -> "第二学期"
    "16" -> "第三学期"
    else -> "学期$xqm"
}
