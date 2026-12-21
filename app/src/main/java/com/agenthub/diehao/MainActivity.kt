```kotlin
package com.agenthub.diehao

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.agenthub.diehao.data.AccountRepository
import com.agenthub.diehao.ui.MainScreen
import com.agenthub.diehao.ui.theme.DiehaoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = AccountRepository(applicationContext)
        setContent {
            DiehaoTheme {
                MainScreen(repository = repository)
            }
        }
    }
}
```
