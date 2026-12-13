package app.fitwidth

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.core.os.LocaleListCompat
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun EditorScreen(
    state: EditorUiState,
    onChoosePhoto: () -> Unit,
    onResize: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val busy = state.phase == Phase.Loading || state.phase == Phase.Resizing
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { Header() },
            bottomBar = {
                BottomBar(
                    state = state,
                    busy = busy,
                    onChoosePhoto = onChoosePhoto,
                    onResize = onResize,
                    onOpenSettings = onOpenSettings,
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.original == null) {
                    EmptyTray(loading = state.phase == Phase.Loading)
                } else {
                    state.saved?.let { saved ->
                        PhotoCard(
                            label = stringResource(R.string.saved_copy),
                            name = saved.displayName,
                            byteSize = saved.byteSize,
                            width = saved.width,
                            height = saved.height,
                            bitmap = state.savedPreview,
                            footer = stringResource(R.string.saved_to, saved.relativePath),
                        )
                    }
                    PhotoCard(
                        label = stringResource(R.string.original),
                        name = state.original.displayName,
                        byteSize = state.original.byteSize,
                        width = state.original.width,
                        height = state.original.height,
                        bitmap = state.preview,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Header() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            LanguageSwitch()
        }
        Text(
            text = stringResource(R.string.tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private enum class AppLanguage {
    System,
    English,
    Chinese,
}

private fun currentAppLanguage(): AppLanguage {
    val locales = AppCompatDelegate.getApplicationLocales()
    if (locales.isEmpty) return AppLanguage.System
    val tag = locales[0]?.toLanguageTag().orEmpty()
    return when {
        tag.startsWith("zh") -> AppLanguage.Chinese
        tag.startsWith("en") -> AppLanguage.English
        else -> AppLanguage.System
    }
}

private fun applyAppLanguage(language: AppLanguage) {
    val locales = when (language) {
        AppLanguage.System -> LocaleListCompat.getEmptyLocaleList()
        AppLanguage.English -> LocaleListCompat.forLanguageTags("en")
        AppLanguage.Chinese -> LocaleListCompat.forLanguageTags("zh-CN")
    }
    if (AppCompatDelegate.getApplicationLocales() != locales) {
        AppCompatDelegate.setApplicationLocales(locales)
    }
}

@Composable
private fun LanguageSwitch() {
    val selected = currentAppLanguage()
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LanguageChip(
            label = stringResource(R.string.language_system),
            description = stringResource(R.string.language_switch_system),
            selected = selected == AppLanguage.System,
            onClick = { applyAppLanguage(AppLanguage.System) },
        )
        LanguageChip(
            label = stringResource(R.string.language_english),
            description = stringResource(R.string.language_switch_english),
            selected = selected == AppLanguage.English,
            onClick = { applyAppLanguage(AppLanguage.English) },
        )
        LanguageChip(
            label = stringResource(R.string.language_chinese),
            description = stringResource(R.string.language_switch_chinese),
            selected = selected == AppLanguage.Chinese,
            onClick = { applyAppLanguage(AppLanguage.Chinese) },
        )
    }
}

@Composable
private fun LanguageChip(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val background = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val content = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = label,
        color = content,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun formatByteSize(bytes: Long): String {
    return when (val scaled = ImageScale.scaleBytes(bytes)) {
        ScaledBytes.Unavailable -> stringResource(R.string.size_unavailable)
        is ScaledBytes.Bytes -> stringResource(R.string.size_bytes, scaled.value)
        is ScaledBytes.Kilobytes -> stringResource(R.string.size_kilobytes, scaled.value)
        is ScaledBytes.Megabytes -> stringResource(R.string.size_megabytes, scaled.value)
        is ScaledBytes.Gigabytes -> stringResource(R.string.size_gigabytes, scaled.value)
    }
}

@Composable
private fun EmptyTray(loading: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.reading),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "1024",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.empty_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PhotoCard(
    label: String,
    name: String,
    byteSize: Long,
    width: Int,
    height: Int,
    bitmap: Bitmap?,
    footer: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    text = stringResource(R.string.preview_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Stat(
                label = stringResource(R.string.file_size),
                value = formatByteSize(byteSize),
                modifier = Modifier.weight(1f),
            )
            Stat(
                label = stringResource(R.string.dimensions),
                value = stringResource(R.string.pixels, width, height),
                modifier = Modifier.weight(1f),
            )
        }
        if (footer != null) {
            Text(
                text = footer,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(text = value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun BottomBar(
    state: EditorUiState,
    busy: Boolean,
    onChoosePhoto: () -> Unit,
    onResize: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.error?.let { text ->
            Notice(
                text = text,
                isError = true,
                onOpenSettings = if (state.showSettings) onOpenSettings else null,
            )
        }
        if (state.error == null) {
            state.message?.let { text ->
                Notice(text = text, isError = false, onOpenSettings = null)
            }
        }
        if (state.original == null) {
            Button(
                onClick = onChoosePhoto,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                ButtonLabel(
                    text = if (busy) {
                        stringResource(R.string.reading)
                    } else {
                        stringResource(R.string.choose_photo)
                    },
                    showProgress = busy,
                )
            }
        } else {
            val canResize = !busy && state.original.width > ImageScale.TARGET_WIDTH_PX
            Button(
                onClick = onResize,
                enabled = canResize,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                ButtonLabel(
                    text = if (state.phase == Phase.Resizing) {
                        stringResource(R.string.resizing)
                    } else {
                        stringResource(R.string.resize)
                    },
                    showProgress = state.phase == Phase.Resizing,
                )
            }
            OutlinedButton(
                onClick = onChoosePhoto,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.choose_another))
            }
        }
    }
}

@Composable
private fun ButtonLabel(text: String, showProgress: Boolean) {
    if (showProgress) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = LocalContentColor.current,
        )
        Spacer(Modifier.width(8.dp))
    }
    Text(text)
}

@Composable
private fun Notice(text: String, isError: Boolean, onOpenSettings: (() -> Unit)?) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(text = text, color = content, style = MaterialTheme.typography.bodyMedium)
        if (onOpenSettings != null) {
            TextButton(
                onClick = onOpenSettings,
                colors = ButtonDefaults.textButtonColors(contentColor = content),
            ) {
                Text(stringResource(R.string.open_settings))
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 800)
@Composable
private fun EditorEmptyPreview() {
    FitWidthTheme {
        EditorScreen(
            state = EditorUiState(),
            onChoosePhoto = {},
            onResize = {},
            onOpenSettings = {},
        )
    }
}
