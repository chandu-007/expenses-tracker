package app.expenses.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.expenses.core.domain.PermissionClaims
import kotlinx.coroutines.launch

/**
 * Privacy (board Privacy, Slice 150, D3): what was two screens, "Privacy: what this app can see" and "Verify it yourself", is one page.
 *  - The headline: "Nothing leaves this phone." while the installed app has no internet permission (`privacy_internet`), and an intro that folds in "Free to use" (owner decision 16, `verify_free`),
 *    with a link to the checks below (`privacy_verify`).
 *  - "Asks for, and why" (`verify_ask`): every permission the app declares, read from the phone now and again on resume ([permissions]), with its reason and "on"/"off" (`privacy_<name>`, `privacy_state_<name>`).
 *  - "Never asks for" (`verify_not_have`, owner decision 18): on Android the kinds of access the installed app's own manifest lacks ([app.expenses.Platform.declaredPermissions], so a permission the build
 *    declares can never be listed), as ticked chips (`verify_not_<id>`). The iPhone has no such list: it states the app's own facts and points to the App Privacy Report, and claims nothing it asks
 *    for (the iPhone build does ask for the camera, for receipts, and Face ID).
 *  - "Check it in a minute" (`verify_airplane`) and the amber OTP line in the board's words (owner decision 17, `verify_fraud`).
 * The page's column keeps the tag `verify_screen`; the back arrow keeps both back tags (`privacy_back`, `verify_back`).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PrivacyScreen(permissions: List<PermissionRow>, canUseInternet: Boolean, onBack: () -> Unit) {
    val platform = LocalPlatform.current
    val declared = remember { platform.declaredPermissions() }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val checks = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = { ScreenHeader("Privacy", onBack, "privacy_back", backAlias = "verify_back") }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("verify_screen"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(48.dp).clip(Radius.S).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        if (canUseInternet) "This app is allowed to use the internet." else "Nothing leaves this phone.",
                        style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }.testTag("privacy_internet"),
                    )
                    Text(
                        (if (canUseInternet) "Check what it sends in the phone's settings. " else "") +
                            "Free, with no account, no sign-in and no ads. Don't take our word for it: every line below can be checked on this phone.",
                        style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.testTag("verify_free"),
                    )
                    TextButton(onClick = { scope.launch { checks.bringIntoView() } }, modifier = Modifier.heightIn(min = 48.dp).testTag("privacy_verify")) { Text("How to check it ›") }
                }

                Section("Asks for, and why", "verify_ask") {
                    Column(Modifier.fillMaxWidth().standardCard().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        if (permissions.isEmpty()) Text("It asks for none.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp))
                        permissions.forEach { p ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 10.dp).testTag("privacy_${p.name}"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.padding(top = 7.dp).size(8.dp).clip(CircleShape).background(if (p.granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text("·", style = MaterialTheme.typography.bodyLarge, color = quiet)
                                        Text(if (p.granted) "on" else "off", style = MaterialTheme.typography.bodyLarge, color = if (p.granted) MaterialTheme.colorScheme.primary else quiet, modifier = Modifier.testTag("privacy_state_${p.name}"))
                                    }
                                    Text(p.why, style = MaterialTheme.typography.bodySmall, color = quiet)
                                }
                            }
                        }
                    }
                    Text("You can take any permission back in the phone's settings; the app keeps working without it, except the feature that needs it.", style = MaterialTheme.typography.bodySmall, color = quiet)
                }

                Section("Never asks for", "verify_not_have") {
                    if (declared != null) {
                        val claims = PermissionClaims.of(declared)
                        // two a row; one a row at large text, where a half row broke "Contacts" and "Microphone" inside the word (200%)
                        val perRow = if (isLargeText()) 1 else 2
                        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = perRow, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            claims.notRequested.forEach { c -> NotAskedChip(c, Modifier.weight(1f)) }
                            if (perRow == 2 && claims.notRequested.size % 2 == 1) Box(Modifier.weight(1f))
                        }
                        Text(PermissionClaims.summary(claims), style = MaterialTheme.typography.bodySmall, color = quiet, modifier = Modifier.testTag("verify_summary"))
                        Text("Read from the installed app just now. Android shows the same under Settings › Apps › RupeeLog › Permissions.", style = MaterialTheme.typography.bodySmall, color = quiet)
                    } else {
                        Text("There is no account and no sign-in.", style = MaterialTheme.typography.bodyMedium)
                        Text("Your entries are kept in the app's own storage on this iPhone, and the app does not send them anywhere.", style = MaterialTheme.typography.bodyMedium)
                        Text("iPhone keeps a record of what each app did. To read it, open Settings, then Privacy & Security, then App Privacy Report. Turn it on, use the app for a few days, then look under App Network Activity.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("verify_privacy_report"))
                    }
                }

                Section("Check it in a minute", "verify_airplane", Modifier.bringIntoViewRequester(checks)) {
                    Text("1. Turn on airplane mode.", style = MaterialTheme.typography.bodyMedium)
                    Text("2. Add an entry, open Reports, save a backup.", style = MaterialTheme.typography.bodyMedium)
                    Text("3. Everything still works: nothing waits for the internet.", style = MaterialTheme.typography.bodyMedium)
                }

                // owner decision 17: the board's words, on the amber wash (a note to keep in mind, said calmly: no exclamation, no "warning")
                Text(
                    "We never ask for your OTP, PIN or password. If anyone does, stop and call your bank on the number on your card.",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().inlineCard(Signal.watch, strength = 0.14f).padding(16.dp).testTag("verify_fraud"),
                )
            }
        }
    }
}

/** A section of the page: its heading (a heading for screen readers) and what is under it; [tag] covers both. */
@Composable
private fun Section(title: String, tag: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() })
        content()
    }
}

/** One kind of access the app does not ask for, as a ticked chip; read out as "Contacts: not requested". */
@Composable
private fun NotAskedChip(c: PermissionClaims.Claim, modifier: Modifier) {
    Row(
        modifier.heightIn(min = 48.dp).standardCard().padding(horizontal = 12.dp, vertical = 10.dp).testTag("verify_not_${c.id}").clearAndSetSemantics { contentDescription = "${c.label}: not requested" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(c.label, style = MaterialTheme.typography.bodyMedium)
    }
}
