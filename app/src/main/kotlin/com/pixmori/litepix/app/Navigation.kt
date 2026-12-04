package com.pixmori.litepix.app

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.pixmori.litepix.app.ui.main.Darkroom

@Composable
fun MainNavigation(
  incomingUris: List<Uri> = emptyList(),
  incomingVersion: Int = 0,
  onConsumeIncoming: () -> Unit = {}
) {
  val backStack = rememberNavBackStack(Main)

  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    entryProvider =
      entryProvider {
        entry<Main> {
          Darkroom(
            incomingUris = incomingUris,
            incomingVersion = incomingVersion,
            onConsumeIncoming = onConsumeIncoming
          )
        }
      },
  )
}
