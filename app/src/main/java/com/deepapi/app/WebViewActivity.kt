package com.deepapi.app

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

class WebViewActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0D1117),
                    surface = Color(0xFF1A1A2E),
                    primary = Color(0xFF4FC3F7)
                )
            ) {
                Surface(color = Color(0xFF0D1117)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // 顶部栏
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { finish() }) {
                                Icon(
                                    Icons.Filled.ArrowBack,
                                    contentDescription = "返回",
                                    tint = Color(0xFF4FC3F7)
                                )
                            }
                            Text(
                                "DeepSeek 使用统计",
                                color = Color.White,
                                fontSize = 16.sp
                            )
                        }

                        // WebView
                        val url = "https://platform.deepseek.com/usage"
                        var isLoading by remember { mutableStateOf(true) }

                        Box(modifier = Modifier.fillMaxSize()) {
                            AndroidView(
                                factory = { ctx ->
                                    android.webkit.WebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.allowFileAccess = false
                                        settings.userAgentString =
                                            "Mozilla/5.0 (Linux; Android 14) DeepAPIApp/1.0"
                                        // 强制 LTR 文字方向，修复输入数字时光标跳到左边的 BUG
                                        textDirection = android.view.View.TEXT_DIRECTION_LTR

                                        webViewClient = object : WebViewClient() {
                                            override fun onPageFinished(
                                                view: android.webkit.WebView?,
                                                url: String?
                                            ) {
                                                isLoading = false
                                                // 强制所有输入框为 LTR，修复华为等手机上输入数字时光标反向的 BUG
                                                view?.evaluateJavascript(
                                                    """(function(){
                                                        var style=document.createElement('style');
                                                        style.innerHTML='input,textarea,select,[contenteditable]{direction:ltr!important;text-align:left!important;}';
                                                        document.head.appendChild(style);
                                                        function fixDir(){document.querySelectorAll('input,textarea,select').forEach(function(el){el.setAttribute('dir','ltr');});}
                                                        fixDir();
                                                        new MutationObserver(function(){fixDir();}).observe(document.body,{childList:true,subtree:true});
                                                    })();""",
                                                    null
                                                )
                                            }

                                            override fun onReceivedError(
                                                view: android.webkit.WebView?,
                                                errorCode: Int,
                                                description: String?,
                                                failingUrl: String?
                                            ) {
                                                isLoading = false
                                                Toast.makeText(
                                                    ctx,
                                                    "加载失败: $description",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                        loadUrl(url)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            if (isLoading) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(androidx.compose.ui.Alignment.TopCenter),
                                    color = Color(0xFF4FC3F7)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
