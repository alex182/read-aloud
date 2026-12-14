package dev.readaloud.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.readaloud.ui.theme.Dimens

/** Placeholder until T5 adds the self-voicing controls. */
@Composable
fun HomeScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(Dimens.screenPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.gap)
    ) {
        Text(
            "Read Aloud",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() }
        )
        Text("Point the camera at text and I will read it to you.", style = MaterialTheme.typography.bodyLarge)
    }
}
