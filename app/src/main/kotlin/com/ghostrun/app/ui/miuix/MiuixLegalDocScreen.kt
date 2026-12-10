package com.ghostrun.app.ui.miuix

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostrun.app.ui.common.LegalBlock
import com.ghostrun.app.ui.common.LegalDocument
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix 主题的法律文档页内容。
 *
 * 顶栏与底色由 [MiuixTabPage] 提供（Glass 顶栏 + 不透明底 + 系统栏安全区），
 * 这里只负责正文排版：章节标题 17sp 半粗、正文 14sp / 23sp 行高、项目符号用
 * 带悬挂缩进的圆点列表。字号与行高参照设置页正文，比关于页的列表行更密，
 * 长文连续阅读不费劲。
 */
@Composable
internal fun MiuixLegalDocScreen(
    doc: LegalDocument,
    nestedScrollConnection: NestedScrollConnection,
    topPadding: Dp,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = topPadding + 14.dp, bottom = 44.dp),
    ) {
        Text(
            text = "最后更新：${doc.updated}",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        doc.blocks.forEach { block ->
            when (block) {
                is LegalBlock.Heading -> Text(
                    text = block.text,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 14.dp, bottom = 5.dp),
                )

                is LegalBlock.Paragraph -> Text(
                    text = block.text,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )

                is LegalBlock.Bullets -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 10.dp),
                ) {
                    block.items.forEach { item ->
                        Row(
                            modifier = Modifier.padding(bottom = 6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "•",
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = 14.sp,
                                lineHeight = 23.sp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item,
                                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.86f),
                                fontSize = 14.sp,
                                lineHeight = 23.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "本文件由 GhostRun 维护，如有疑问可在 GitHub Issues 反馈。",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}
