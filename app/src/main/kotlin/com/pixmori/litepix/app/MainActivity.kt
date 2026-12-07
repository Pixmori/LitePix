package com.pixmori.litepix.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.pixmori.litepix.app.data.ImageProcessor
import com.pixmori.litepix.app.data.LanguagePreference
import com.pixmori.litepix.app.ui.theme.LitePixTheme
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
  private var incomingUris by mutableStateOf<List<Uri>>(emptyList())
  private var incomingVersion by mutableIntStateOf(0)

  override fun attachBaseContext(newBase: Context) {
    val prefName = newBase.getSharedPreferences("darkroom", Context.MODE_PRIVATE).getString("language", null)
    val language = LanguagePreference.entries.firstOrNull { it.name == prefName } ?: LanguagePreference.SYSTEM
    val tag = language.tag
    if (tag == null) {
      super.attachBaseContext(newBase)
    } else {
      val locale = Locale.forLanguageTag(tag)
      val config = Configuration(newBase.resources.configuration).apply {
        setLocale(locale)
        setLayoutDirection(locale)
      }
      super.attachBaseContext(newBase.createConfigurationContext(config))
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (savedInstanceState == null) {
      dispatchIncomingIntent(intent)
      lifecycleScope.launch { ImageProcessor.cleanupStaleSharedCache(applicationContext) }
    } else {
      incomingUris = savedInstanceState.getStringArrayList("incomingUris").orEmpty().map(Uri::parse)
    }

    enableEdgeToEdge()
    setContent {
      LitePixTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          val version = incomingVersion
          MainNavigation(
            incomingUris = incomingUris,
            incomingVersion = version,
            onConsumeIncoming = { if (incomingVersion == version) incomingUris = emptyList() }
          )
        }
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    if (incomingUris.isNotEmpty()) {
      outState.putStringArrayList("incomingUris", ArrayList(incomingUris.map(Uri::toString)))
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    dispatchIncomingIntent(intent)
  }

  private fun dispatchIncomingIntent(intent: Intent?) {
    val uris = extractSharedImageUris(intent)
    if (uris.isNotEmpty()) {
      incomingUris = uris
      incomingVersion += 1
    }
  }
}

internal fun extractSharedImageUris(intent: Intent?): List<Uri> {
  if (intent == null) return emptyList()
  val uris = linkedSetOf<Uri>()
  when (intent.action) {
    Intent.ACTION_SEND -> {
      IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
    }
    Intent.ACTION_SEND_MULTIPLE -> {
      IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::addAll)
    }
    else -> return emptyList()
  }
  val clipData = intent.clipData
  if (uris.isEmpty() && clipData != null) {
    for (i in 0 until clipData.itemCount) {
      clipData.getItemAt(i).uri?.let(uris::add)
    }
  }
  return uris.toList()
}
