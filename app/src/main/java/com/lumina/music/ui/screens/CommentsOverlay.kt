package com.lumina.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.music.data.model.SongComment
import com.lumina.music.ui.CommentsUiState
import com.lumina.music.ui.components.AlbumCoverImage
import com.lumina.music.ui.components.LiquidGlassOrb
import com.lumina.music.ui.components.blockTouchThrough
import com.lumina.music.ui.components.formatPlayCount
import com.lumina.music.ui.components.liquidSpringClick
import com.lumina.music.ui.theme.LuminaPalette

@Composable
fun SongCommentsOverlay(
    state: CommentsUiState,
    isLoggedInNetease: Boolean,
    darkGlassMode: Boolean,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectReplyTarget: (SongComment?) -> Unit,
    onSubmitComment: (String) -> Unit,
    onToggleLike: (SongComment) -> Unit,
    onOpenLogin: () -> Unit,
) {
    val bgCanvas = if (darkGlassMode) Color(0xFF0A0B0F) else Color(0xFFF5F6F8)
    val cardBg = if (darkGlassMode) Color(0xFF15171F) else Color(0xFFFFFFFF)
    val softBg = if (darkGlassMode) Color(0xFF1F222E) else Color(0xFFEDF0F4)
    val inkPrimary = if (darkGlassMode) Color(0xFFF4F6FA) else Color(0xFF141518)
    val inkSecondary = if (darkGlassMode) Color(0xFF9DA3B2) else Color(0xFF6E737D)
    val inkTertiary = if (darkGlassMode) Color(0xFF666D7E) else Color(0xFF9EA4B0)
    val dividerColor = if (darkGlassMode) Color(0xFF242836) else Color(0xFFE7EAF0)
    val primaryBtnBg = if (darkGlassMode) Color(0xFFF4F6FA) else Color(0xFF141518)
    val primaryBtnFg = if (darkGlassMode) Color(0xFF0E1015) else Color(0xFFFFFFFF)

    var draft by remember(state.track?.id, state.replyTarget?.commentId) { mutableStateOf("") }
    LaunchedEffect(state.postedSuccessSeq) {
        if (state.postedSuccessSeq > 0) {
            draft = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchThrough()
            .background(bgCanvas)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LiquidGlassOrb(
                onClick = onClose,
                size = 40.dp,
                darkModeOverride = darkGlassMode,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭评论",
                    tint = inkPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val countLabel = if (state.total > 0) " (${formatCommentCount(state.total)})" else ""
                Text(
                    text = "网易云评论$countLabel",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.track?.let { t ->
                    Text(
                        text = "${t.title} · ${t.artist}",
                        fontSize = 11.5.sp,
                        color = inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            LiquidGlassOrb(
                onClick = onRefresh,
                size = 40.dp,
                darkModeOverride = darkGlassMode,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新评论",
                    tint = inkPrimary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        // Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(
                            color = inkPrimary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("正在加载网易云乐评...", fontSize = 13.sp, color = inkSecondary)
                    }
                }
                !state.errorMessage.isNullOrBlank() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = state.errorMessage,
                            fontSize = 14.sp,
                            color = inkSecondary,
                        )
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(primaryBtnBg)
                                .liquidSpringClick(onClick = onRefresh)
                                .padding(horizontal = 20.dp, vertical = 9.dp),
                        ) {
                            Text("重新加载", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = primaryBtnFg)
                        }
                    }
                }
                state.hotComments.isEmpty() && state.latestComments.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("暂时还没有评论，来抢第一个沙发吧", fontSize = 14.sp, color = inkSecondary)
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (state.hotComments.isNotEmpty()) {
                            item(key = "sec_hot") {
                                Text(
                                    text = "精彩热评",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = inkPrimary,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                )
                            }
                            items(state.hotComments, key = { "hot_${it.commentId}" }) { cmt ->
                                CommentItemCard(
                                    comment = cmt,
                                    cardBg = cardBg,
                                    softBg = softBg,
                                    inkPrimary = inkPrimary,
                                    inkSecondary = inkSecondary,
                                    inkTertiary = inkTertiary,
                                    borderColor = dividerColor,
                                    onLike = { onToggleLike(cmt) },
                                    onReply = {
                                        if (isLoggedInNetease) onSelectReplyTarget(cmt)
                                        else onOpenLogin()
                                    },
                                )
                            }
                        }

                        if (state.latestComments.isNotEmpty()) {
                            item(key = "sec_latest") {
                                Text(
                                    text = "最新评论",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = inkPrimary,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                                )
                            }
                            items(state.latestComments, key = { "new_${it.commentId}" }) { cmt ->
                                CommentItemCard(
                                    comment = cmt,
                                    cardBg = cardBg,
                                    softBg = softBg,
                                    inkPrimary = inkPrimary,
                                    inkSecondary = inkSecondary,
                                    inkTertiary = inkTertiary,
                                    borderColor = dividerColor,
                                    onLike = { onToggleLike(cmt) },
                                    onReply = {
                                        if (isLoggedInNetease) onSelectReplyTarget(cmt)
                                        else onOpenLogin()
                                    },
                                )
                            }
                        }

                        if (state.hasMore) {
                            item(key = "load_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(cardBg)
                                            .border(0.8.dp, dividerColor, RoundedCornerShape(18.dp))
                                            .liquidSpringClick(enabled = !state.isLoadingMore, onClick = onLoadMore)
                                            .padding(horizontal = 20.dp, vertical = 9.dp),
                                    ) {
                                        if (state.isLoadingMore) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = inkPrimary,
                                            )
                                        } else {
                                            Text("加载更多评论", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = inkPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Bottom Composer Bar
        HorizontalDivider(color = dividerColor, thickness = 0.6.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .blockTouchThrough()
                .background(cardBg)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (isLoggedInNetease) {
                state.replyTarget?.let { target ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(softBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "回复 @${target.nickname}：${target.content}",
                            fontSize = 11.5.sp,
                            color = inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "取消回复",
                            tint = inkTertiary,
                            modifier = Modifier
                                .size(16.dp)
                                .liquidSpringClick { onSelectReplyTarget(null) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(softBg)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = state.replyTarget?.let { "回复 @${it.nickname}..." } ?: "写下你的网易云乐评...",
                                fontSize = 13.5.sp,
                                color = inkTertiary,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            maxLines = 3,
                            textStyle = TextStyle(
                                fontSize = 13.5.sp,
                                color = inkPrimary,
                                lineHeight = 19.sp,
                            ),
                            cursorBrush = SolidColor(LuminaPalette.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draft.isNotBlank() && !state.isPosting) {
                                        onSubmitComment(draft)
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    val canSend = draft.isNotBlank() && !state.isPosting && state.neteaseSongId.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (canSend) LuminaPalette.Accent else softBg)
                            .liquidSpringClick(enabled = canSend, pressedScale = 0.88f) {
                                onSubmitComment(draft)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isPosting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "发送评论",
                                tint = if (canSend) Color.White else inkTertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "登录网易云账号后可发表与点赞评论",
                        fontSize = 12.5.sp,
                        color = inkSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(primaryBtnBg)
                            .liquidSpringClick(pressedScale = 0.94f, onClick = onOpenLogin)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "去登录",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryBtnFg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentItemCard(
    comment: SongComment,
    cardBg: Color,
    softBg: Color,
    inkPrimary: Color,
    inkSecondary: Color,
    inkTertiary: Color,
    borderColor: Color,
    onLike: () -> Unit,
    onReply: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(0.7.dp, borderColor, RoundedCornerShape(18.dp))
            .liquidSpringClick(pressedScale = 0.99f, onClick = onReply)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumCoverImage(
                url = comment.avatarUrl,
                modifier = Modifier.size(34.dp),
                cornerRadius = 17.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = comment.nickname,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    append(comment.timeStr)
                    if (comment.ipLocation.isNotBlank()) {
                        append(" · ")
                        append(comment.ipLocation)
                    }
                }
                Text(
                    text = meta,
                    fontSize = 11.sp,
                    color = inkTertiary,
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .liquidSpringClick(pressedScale = 0.86f, onClick = onLike)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (comment.likedCount > 0) {
                    Text(
                        text = formatCommentCount(comment.likedCount),
                        fontSize = 11.5.sp,
                        fontWeight = if (comment.liked) FontWeight.Bold else FontWeight.Medium,
                        color = if (comment.liked) LuminaPalette.Accent else inkTertiary,
                    )
                }
                Icon(
                    imageVector = if (comment.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                    contentDescription = "点赞",
                    tint = if (comment.liked) LuminaPalette.Accent else inkTertiary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        Spacer(Modifier.height(9.dp))

        Text(
            text = comment.content,
            fontSize = 14.sp,
            color = inkPrimary,
            lineHeight = 20.5.sp,
        )

        if (comment.repliedUser.isNotBlank() && comment.repliedContent.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(softBg)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "@${comment.repliedUser}：${comment.repliedContent}",
                    fontSize = 12.sp,
                    color = inkSecondary,
                    lineHeight = 17.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatCommentCount(count: Int): String = when {
    count >= 10_000 -> formatPlayCount(count.toLong())
    else -> count.toString()
}
