package com.maxrave.simpmusic.ui.screen.other

import androidx.compose.foundation.Image
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.maxrave.domain.extension.now
import com.maxrave.simpmusic.expect.openUrl
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.extension.titleMarquee
import com.maxrave.simpmusic.extension.ultraThinBarStyle
import com.maxrave.simpmusic.ui.component.RippleIconButton
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.utils.VersionManager
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.*

/** OpenPulse's own "About" page: what the app is, where to find it, and what it is built on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditScreen(
    paddingValues: PaddingValues,
    navController: NavController,
) {
    val hazeState = rememberHazeState()
    val scrollState = rememberScrollState()
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(top = 64.dp)
                .verticalScroll(scrollState)
                .hazeSource(state = hazeState),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(30.dp))

        Image(
            painter = painterResource(Res.drawable.app_icon),
            contentDescription = null,
            modifier =
                Modifier
                    .size(140.dp)
                    .clip(RoundedCornerShape(32.dp)),
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = VersionManager.appName,
            style = typo().titleLarge,
            fontSize = 24.sp,
        )
        Text(
            text = stringResource(Res.string.version_format, VersionManager.getVersionName()),
            style = typo().bodySmall,
            fontSize = 13.sp,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(Res.string.op_about_text),
            style = typo().bodyMedium,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 25.dp),
            textAlign = TextAlign.Start,
        )

        Spacer(modifier = Modifier.height(16.dp))

        AboutLink(
            title = stringResource(Res.string.op_about_github),
            subtitle = stringResource(Res.string.op_about_github_sub),
            url = "https://github.com/AlphaMiro9/OpenPulse",
        )
        AboutLink(
            title = stringResource(Res.string.op_about_releases),
            subtitle = stringResource(Res.string.op_about_releases_sub),
            url = "https://github.com/AlphaMiro9/OpenPulse/releases",
        )
        AboutLink(
            title = stringResource(Res.string.op_about_issue),
            subtitle = stringResource(Res.string.op_about_issue_sub),
            url = "https://github.com/AlphaMiro9/OpenPulse/issues",
        )

        Spacer(modifier = Modifier.height(16.dp))

        // The GPL asks forks to keep saying where they come from; this is that notice.
        Text(
            text = stringResource(Res.string.op_about_based_on),
            style = typo().titleMedium,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 25.dp),
        )
        Text(
            text = stringResource(Res.string.op_about_based_on_text),
            style = typo().bodySmall,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 25.dp, vertical = 4.dp),
        )
        AboutLink(
            title = stringResource(Res.string.op_about_simpmusic),
            // SimpMusic's license asks for exactly this line, so it is not translated.
            subtitle = "Based on SimpMusic by maxrave-dev - https://github.com/maxrave-dev/SimpMusic",
            url = "https://github.com/maxrave-dev/SimpMusic",
        )
        AboutLink(
            title = stringResource(Res.string.op_about_freetube),
            subtitle = "github.com/FreeTubeApp/FreeTube",
            url = "https://github.com/FreeTubeApp/FreeTube",
        )
        AboutLink(
            title = stringResource(Res.string.op_about_newpipe),
            subtitle = "github.com/TeamNewPipe/NewPipeExtractor",
            url = "https://github.com/TeamNewPipe/NewPipeExtractor",
        )

        Spacer(modifier = Modifier.height(10.dp))

        val legalDisclaimer by produceState<String?>(null) {
            value = Res.readBytes("files/legal_disclaimer.md").decodeToString()
        }
        legalDisclaimer?.let {
            Markdown(
                it,
                typography =
                    markdownTypography(
                        h2 = typo().titleMedium,
                        h3 = typo().labelSmall,
                        text = typo().bodyMedium,
                        paragraph = typo().bodyMedium,
                        bullet = typo().bodyMedium,
                        textLink = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)),
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 25.dp, vertical = 10.dp),
            )
        }

        Text(
            text = stringResource(Res.string.op_about_copyright, now().year.toString()),
            style = typo().bodySmall,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 25.dp, vertical = 5.dp),
            textAlign = TextAlign.Start,
        )

        Spacer(modifier = Modifier.height(200.dp))
    }
    VerticalScrollBar(
        scrollState = scrollState,
        modifier = Modifier.padding(top = paddingValues.calculateTopPadding() + 64.dp, bottom = DesktopMiniPlayerClearance),
    )
    TopAppBar(
        modifier =
            Modifier
                .hazeBlur(HazeInput.Sources(hazeState), ultraThinBarStyle()),
        title = {
            Text(
                text = stringResource(Res.string.op_about_title),
                style = typo().titleMedium,
                maxLines = 1,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(
                            align = Alignment.CenterVertically,
                        ).titleMarquee(
                            iterations = Int.MAX_VALUE,
                            animationMode = MarqueeAnimationMode.Immediately,
                        ).focusable(),
            )
        },
        navigationIcon = {
            Box(Modifier.padding(horizontal = 5.dp)) {
                RippleIconButton(
                    SimpIcons.ArrowBackIosNew,
                    Modifier
                        .size(32.dp),
                    true,
                    tint = MaterialTheme.colorScheme.onSurface,
                ) {
                    navController.navigateUp()
                }
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                Color.Transparent,
                Color.Unspecified,
                Color.Unspecified,
                Color.Unspecified,
                Color.Unspecified,
            ),
    )
}

/** One tappable row: a title with a short line below it, opening [url]. */
@Composable
private fun AboutLink(
    title: String,
    subtitle: String,
    url: String,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { openUrl(url) }
            .padding(horizontal = 25.dp, vertical = 10.dp),
    ) {
        Text(title, style = typo().labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Text(subtitle, style = typo().bodySmall)
    }
}
