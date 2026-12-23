package io.github.tensaiapp.ui.components

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tensaiapp.R
import io.github.tensaiapp.ui.theme.TensaiMono
import java.net.IDN
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Whether the chat on screen has read personal data ([io.github.tensaiapp.agent.ConversationTrust.readPersonal]).
 * `true` until a [LinkDialogHost] says otherwise: a caller that forgets gets the dialog.
 */
internal val LocalChatReadPersonal = compositionLocalOf { true }

/** Asks the closest [LinkDialogHost] to show an address, `null` without one. */
internal val LocalAskLink = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Holds the dialog of the links tapped in [content]. It goes above a list, whose items come and go while a reply
 * streams, and its address survives a rotation. [readPersonal] is [LocalChatReadPersonal] for [content].
 */
@Composable
internal fun LinkDialogHost(readPersonal: Boolean, content: @Composable () -> Unit) {
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    val ask = remember { { address: String -> asking = address } }
    val uriHandler = LocalUriHandler.current
    CompositionLocalProvider(LocalChatReadPersonal provides readPersonal, LocalAskLink provides ask, content = content)
    asking?.let(::webAddress)?.let { url ->
        LinkDialog(url = url, onOpen = { uriHandler.openLink(url) }, onDismiss = { asking = null })
    }
}

/** A phone with no browser throws, the default link handler swallows it too. */
internal fun UriHandler.openLink(url: HttpUrl) {
    runCatching { openUri(url.toString()) }
}

/** What a tap on a link does. */
internal enum class LinkTapAction { Open, Ask, Nothing }

internal fun linkTapAction(text: String, destination: String, readPersonal: Boolean): LinkTapAction = when {
    webAddress(destination) == null -> LinkTapAction.Nothing
    opensDirectly(text, destination, readPersonal) -> LinkTapAction.Open
    else -> LinkTapAction.Ask
}

/**
 * [destination] as the address a browser would go to, `null` for one that is not a web link. OkHttp reads it the way
 * browsers do (`\` as `/`, the host percent-decoded and in its ASCII form), and its `toString` is ASCII only.
 */
internal fun webAddress(destination: String): HttpUrl? = if (isWebLink(destination)) destination.trim().toHttpUrlOrNull() else null

/**
 * Whether a tap on the link [text] to [destination] opens it at once rather than showing the address first: only when
 * the text already is that address (the scheme and a trailing slash may be missing), and never in a chat that has read
 * personal data, where the address itself can carry it. The query and fragment must be written too, they can carry data.
 */
internal fun opensDirectly(text: String, destination: String, readPersonal: Boolean): Boolean {
    if (readPersonal) return false
    val shown = text.trim()
    val target = destination.trim()
    // Anything else can pass for something it is not: look-alike letters, invisible and bidi characters.
    if (!(shown + target).all { it in '!'..'~' }) return false
    val url = webAddress(target) ?: return false
    val written = webAddress(if (isWebLink(shown)) shown else "${url.scheme}://$shown") ?: return false
    // `user@host` reads as going to `user`.
    if (listOf(url, written).any { it.username.isNotEmpty() || it.password.isNotEmpty() }) return false
    return written.scheme == url.scheme && written.host == url.host && written.port == url.port &&
        written.encodedPath.removeSuffix("/") == url.encodedPath.removeSuffix("/") &&
        written.encodedQuery == url.encodedQuery && written.encodedFragment == url.encodedFragment
}

/**
 * An address as the dialog writes it: [full] is what opens and gets copied, [host] where the real host is in it.
 * [domain] is the part of the host someone registered, written first and in bold: the whole host when there is none
 * (an IP address, `localhost`). A long run of subdomains cannot push it out of sight. [unicodeHost] is how a punycode host reads, `null` for a plain one.
 */
internal data class LinkAddress(val full: String, val host: IntRange, val domain: String, val unicodeHost: String?)

/** [registeredDomain] is OkHttp's public suffix lookup, whose list is an Android asset: a JVM test passes its own. */
internal fun linkAddress(url: HttpUrl, registeredDomain: (HttpUrl) -> String? = HttpUrl::topPrivateDomain): LinkAddress {
    val full = url.toString()
    var start = url.scheme.length + "://".length
    // An `@` of the user info itself is percent-encoded, the first one ends it.
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) start = full.indexOf('@', start) + 1
    // An IPv6 host is bracketed in the address.
    val length = url.host.length + if (':' in url.host) 2 else 0
    val unicode = IDN.toUnicode(url.host).takeIf { decoded ->
        decoded != url.host && decoded.none { Character.getType(it).toByte() in setOf(Character.CONTROL, Character.FORMAT) }
    }
    // A list that does not load leaves the whole host, not a crash.
    val domain = runCatching { registeredDomain(url) }.getOrNull() ?: url.host
    return LinkAddress(full, start until start + length, domain, unicode)
}

/** The whole address of a tapped link, before anything opens. */
@Composable
internal fun LinkDialog(url: HttpUrl, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val address = linkAddress(url)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copiedToast = stringResource(R.string.chat_copied)
    TensaiDialog(
        onDismissRequest = onDismiss,
        icon = Icons.AutoMirrored.Filled.OpenInNew,
        iconTint = MaterialTheme.colorScheme.primary,
        title = stringResource(R.string.link_dialog_title),
        body = stringResource(R.string.link_dialog_body),
        actions = listOf(
            TensaiDialogAction(stringResource(R.string.action_cancel), onDismiss),
            TensaiDialogAction(stringResource(R.string.link_dialog_copy), {
                clipboard.setText(AnnotatedString(address.full))
                // From Android 13 the system shows its own clipboard preview.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }),
            TensaiDialogAction(stringResource(R.string.link_dialog_open), {
                onOpen()
                onDismiss()
            }),
        ),
    ) {
        // Scrolls rather than cuts: an address is shown whole, left to right in every language.
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
        ) {
            val ltr = TextStyle(textDirection = TextDirection.Ltr)
            Text(
                text = address.domain,
                style = ltr,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            address.unicodeHost?.let {
                Text(
                    text = stringResource(R.string.link_dialog_reads_as, it),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            val hostStyle = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(
                text = buildAnnotatedString {
                    append(address.full)
                    addStyle(hostStyle, address.host.first, address.host.last + 1)
                },
                style = ltr,
                fontFamily = TensaiMono,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
