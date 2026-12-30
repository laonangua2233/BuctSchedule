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

private const val COURSE_PAGE_URL = ZfApiClient.DEFAULT_BASE_URL + ZfApiClient.KBCX_INDEX_PATH
private const val SID_HOST = "sidportal.buct.edu.cn"
private const val ZF_HOST = "jwglxt.buct.edu.cn"
private const val SCHEDULE_PAGE_MARKER = "/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html"
private const val SID_LOGIN_URL = ZfApiClient.SID_LOGIN_URL

/** 新版统一身份认证页的错误回显：失败后服务端会在登录页渲染 #login-error-msg。 */
private val READ_SID_ERROR_JS = """
(function(){
  function readError(){
    try {
      var msgEl = document.getElementById('login-error-msg');
      var toastEl = document.querySelector('.error-toast');
      var codeEl = document.getElementById('login-error-code');
      var msg = ((msgEl && msgEl.innerText) || '').trim();
      var toast = ((toastEl && toastEl.innerText) || '').trim();
      var code = ((codeEl && codeEl.innerText) || '').trim();
      if (msg || toast) { return msg || toast; }
      if (code) { return '错误码 ' + code; }
    } catch (e) {}
    return '';
  }
  function report(){
    var err = readError();
    if (err) { window.BuctImportBridge.onCasResponse(JSON.stringify({error: err})); return true; }
    return false;
  }
  if (report()) { return; }
  var tries = 0;
  var timer = setInterval(function(){
    tries++;
    if (report() || tries >= 6) { clearInterval(timer); }
  }, 700);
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
    var currentUrl by remember { mutableStateOf(SID_LOGIN_URL) }
    var casUsername by remember { mutableStateOf("") }
    var casPassword by remember { mutableStateOf("") }
    var casStatus by remember { mutableStateOf("") }
    var casLoginPending by remember { mutableStateOf(false) }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }

    fun load(url: String) {
        currentUrl = url
        loadError = null
        casStatus = ""
        casLoginPending = false
        webViewHolder[0]?.loadUrl(url)
    }

    fun handleCasResponse(json: String) {
        casLoginPending = false
        val obj = runCatching { org.json.JSONObject(json) }.getOrNull()
        val error = obj?.optString("error").orEmpty()
        val code = obj?.optInt("code", -1) ?: -1
        val msg = obj?.optString("msg").orEmpty()
        casStatus = when {
            error.isNotBlank() -> "统一身份认证登录失败：$error"
            msg.isNotBlank() -> "统一身份认证返回：$msg（code=$code）"
            else -> "统一身份认证返回：$json".take(160)
        }
    }

    fun submitCasLogin() {
        val web = webViewHolder[0]
        if (web == null || casUsername.isBlank() || casPassword.isBlank()) {
            casStatus = "请输入学号和密码"
            return
        }
        if (casLoginPending) return
        casLoginPending = true
        casStatus = "正在提交登录…"
        web.evaluateJavascript(quickLoginJs(casUsername.trim(), casPassword), null)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "使用学校新版统一身份认证（sidportal.buct.edu.cn）登录：输入学号和统一身份认证密码，" +
                "登录成功后会自动进入课表页并每 2 秒尝试抓取。若需要短信或二次验证，请在下方网页中完成。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Row(modifier = Modifier.padding(horizontal = 8.dp)) {
            OutlinedButton(onClick = { load(SID_LOGIN_URL) }) { Text("统一身份认证登录") }
            OutlinedButton(onClick = { load(COURSE_PAGE_URL) }) { Text("课表页直链") }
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
        val currentHost = runCatching { Uri.parse(currentUrl).host }.getOrNull().orEmpty()
        if (currentHost.endsWith(SID_HOST)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    text = "统一身份认证快速登录（App 输入框）",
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
                        color = if (
                            casStatus.startsWith("统一身份认证登录失败") ||
                            casStatus.startsWith("统一身份认证返回")
                        ) {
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
                        override fun onPageStarted(
                            view: WebView?,
                            url: String?,
                            favicon: android.graphics.Bitmap?,
                        ) {
                            super.onPageStarted(view, url, favicon)
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                                loadError = null
                            }
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            if (!url.isNullOrBlank()) currentUrl = url
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            loadError = null
                            val target = url ?: return
                            currentUrl = target
                            val host = runCatching { Uri.parse(target).host }.getOrNull().orEmpty()
                            when {
                                host.endsWith(SID_HOST) -> {
                                    if (casLoginPending) {
                                        if (target.contains("/login")) {
                                            // 登录失败时服务端会返回带错误提示的登录页
                                            view?.evaluateJavascript(READ_SID_ERROR_JS, null)
                                        } else {
                                            casLoginPending = false
                                            casStatus = "请在下方网页中完成后续验证（如短信/二次验证）"
                                        }
                                    }
                                }

                                host.endsWith(ZF_HOST) -> {
                                    val wasPending = casLoginPending
                                    casLoginPending = false
                                    when {
                                        target.contains("/jwglxt/xtgl/login_slogin.html") -> {
                                            if (wasPending) {
                                                casStatus = "统一身份认证已通过，但教务系统尚未登录，请点「课表页直链」重试"
                                            }
                                        }

                                        target.contains("/sso/jziotlogin") -> Unit

                                        target.contains(SCHEDULE_PAGE_MARKER) -> {
                                            if (wasPending) casStatus = "登录成功，正在抓取课表…"
                                            view?.evaluateJavascript(CAPTURE_JS, null)
                                        }

                                        else -> {
                                            // 已登录进入教务首页：自动打开课表页，CAPTURE_JS 在那里抓取
                                            if (wasPending) casStatus = "登录成功，正在进入课表页…"
                                            load(COURSE_PAGE_URL)
                                        }
                                    }
                                }

                                else -> view?.evaluateJavascript(CAPTURE_JS, null)
                            }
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
                                val host = request.url?.host.orEmpty()
                                val sidAuthError = host.endsWith(SID_HOST) && errorResponse.statusCode in 400..499
                                // 新统一认证登录失败时返回 401 + 已渲染错误提示的登录页，不当作网页加载失败
                                if (!sidAuthError) {
                                    loadError = "网页返回 HTTP ${errorResponse.statusCode} ${errorResponse.reasonPhrase}"
                                }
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

/**
 * 在已加载的新版统一身份认证页里复刻 #normalLoginForm 的真实提交：
 * 页面 JS 原本会追加 croypto / password / captcha_payload 三个隐藏字段，
 * 这里用页面自带的 CryptoJS 做 AES-128-ECB-PKCS7 加密后直接 form.submit()。
 * 统一身份认证登录流程的 execution 已在隐藏字段里，提交到 /login 即可。
 */
private fun quickLoginJs(username: String, password: String): String {
    val userLiteral = org.json.JSONObject.quote(username)
    val passLiteral = org.json.JSONObject.quote(password)
    return """
    (function(){
      try {
        var form = document.getElementById('normalLoginForm');
        var keyEl = document.getElementById('login-croypto');
        if (!form || !keyEl) {
          window.BuctImportBridge.onCasResponse(JSON.stringify({error:'登录页尚未就绪，请稍候重试'}));
          return;
        }
        var captchaEl = document.getElementById('captcha-url');
        var captchaUrl = ((captchaEl && captchaEl.innerText) || '').trim();
        if (captchaUrl.length > 0) {
          window.BuctImportBridge.onCasResponse(JSON.stringify({error:'当前需要图形验证码，请直接在下方网页中完成登录'}));
          return;
        }
        if (typeof CryptoJS === 'undefined') {
          window.BuctImportBridge.onCasResponse(JSON.stringify({error:'登录页加密脚本尚未就绪，请稍候重试'}));
          return;
        }
        var key = keyEl.innerText.trim();
        function enc(s) {
          var k = CryptoJS.enc.Base64.parse(key);
          return CryptoJS.AES.encrypt(s, k, {mode: CryptoJS.mode.ECB, padding: CryptoJS.pad.Pkcs7}).toString();
        }
        function setField(name, value) {
          var el = form.querySelector('input[name="' + name + '"]');
          if (!el) {
            el = document.createElement('input');
            el.type = 'hidden';
            el.name = name;
            form.appendChild(el);
          }
          el.value = value;
        }
        setField('username', $userLiteral);
        setField('croypto', key);
        setField('password', enc($passLiteral));
        setField('captcha_payload', enc('{}'));
        var action = form.getAttribute('action') || '';
        if (action.indexOf('login') === -1) { form.setAttribute('action', 'login'); }
        form.submit();
      } catch (e) {
        window.BuctImportBridge.onCasResponse(JSON.stringify({error: 'ERR:' + e.message}));
      }
    })();
    """.trimIndent()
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
            label = { Text("统一身份认证密码") },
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
            text = "密码只在内存中用于本次登录，绝不落盘；直连走新版统一身份认证（AES 加密提交）。" +
                "若账号需要图形验证码、短信或二次验证，请改用「网页授权导入」。",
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
