package com.example.twirlly.ui.moderation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * Firestore `users/{uid}` ban payload mapped into UI state for Twirlly.
 */
data class BanNoticeUiState(
    val isBanned: Boolean = false,
    val title: String = "Account Banned",
    val violationSummary: String =
        "The content you posted violated our community guidelines under the nudity policy.",
    val region: String = "General",
    val claimCategory: String = "Nudity",
    val offendingMediaUrl: String? = null,
    val mediaTag: String = "FLAGGED PHOTO",
    val reviewWindowText: String = "Reviews and appeals take up to 72 hours.",
    val hasSubmittedAppeal: Boolean = false,
    val statusNote: String? = null,
    val isSubmittingAction: Boolean = false
)

@Composable
fun AccountBannedScreen(
    state: BanNoticeUiState,
    onAppealClick: () -> Unit,
    onReviewClick: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFF0E1015)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = state.title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFF5A5F)
            )

            Text(
                text = state.violationSummary,
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFF3F4F6)
            )

            // Violation metadata: Region & Claim (e.g., Nudity)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF181B24))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Region: ${state.region}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE5E7EB)
                    )
                    Text(
                        text = "Claim: ${state.claimCategory}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFCA5A5)
                    )
                }
            }

            // Offending photo + tag overlay
            if (!state.offendingMediaUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF181B24))
                ) {
                    AsyncImage(
                        model = state.offendingMediaUrl,
                        contentDescription = "Flagged content",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xCC991B1B))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = state.mediaTag,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            // 72-hour turnaround notice
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1D2230))
            ) {
                Text(
                    text = state.reviewWindowText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFD1D5DB),
                    modifier = Modifier.padding(14.dp)
                )
            }

            if (!state.statusNote.isNullOrBlank()) {
                Text(
                    text = state.statusNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF93C5FD)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Primary actions: Appeal & Review
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onAppealClick,
                    enabled = !state.isSubmittingAction && !state.hasSubmittedAppeal,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFEF4444),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = if (state.hasSubmittedAppeal) "Appeal Sent" else "Appeal",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onReviewClick,
                    enabled = !state.isSubmittingAction,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = "Review",
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }

            OutlinedButton(
                onClick = onSignOutClick,
                enabled = !state.isSubmittingAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text(
                    text = "Sign Out",
                    color = Color(0xFFD1D5DB)
                )
            }

            Spacer(modifier = Modifier.size(12.dp))
        }
    }
}
