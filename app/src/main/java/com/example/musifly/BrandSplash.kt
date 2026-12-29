package com.example.musifly

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musifly.ui.theme.BrushedSilver
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.OrbitronFamily
import com.example.musifly.ui.theme.PolishedPlatinum
import com.example.musifly.ui.theme.polishedSilverText

/**
 * Brief branded launch splash. The 9:16 source logo carries large starry margins above and
 * below the wordmark, so it is shown in a centered 2:1 crop: [ContentScale.Crop] trims the
 * excess top/bottom padding while keeping the full 3D chrome "MUSIFLY" text crisp and
 * centered on the `#050608` obsidian black surface.
 */
@Composable
fun BrandSplash(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().background(ObsidianBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .aspectRatio(2f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ObsidianBlack)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.musifly_logo),
                    contentDescription = "Musifly logo",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Musifly",
                color = PolishedPlatinum,
                fontFamily = OrbitronFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.polishedSilverText()
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Music isn't a subscription",
                color = BrushedSilver.copy(alpha = 0.75f),
                fontSize = 12.sp
            )
        }
    }
}
