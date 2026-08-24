package com.buct.schedule.ui

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.Context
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
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "在下方网页中登录教务系统并打开「学期理论课表」页面，应用会每 2 秒自动尝试抓取一次课表。" +
                "若登录页跳转到统一身份认证/需要验证码，也可正常完成。密码仅用于本次登录，不会保存。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        AndroidView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString?.let { ua ->
                        settings.userAgentString = ua.replace("; wv", "").replace("Version/4.0", "")
                    }
                    addJavascriptInterface(ImportJsBridge(vm::onWebJson), "BuctImportBridge")
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(CAPTURE_JS, null)
                        }
                    }
                    loadUrl(COURSE_PAGE_URL)
                }
            },
            update = {},
        )
    }
}

private class ImportJsBridge(private val onJson: (String) -> Unit) {
    @JavascriptInterface
    fun onResult(json: String) {
        Handler(Looper.getMainLooper()).post { onJson(json) }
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
