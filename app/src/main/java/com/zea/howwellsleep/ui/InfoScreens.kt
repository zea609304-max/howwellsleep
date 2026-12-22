package com.zea.howwellsleep.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.AnnotatedString
import com.zea.howwellsleep.data.Store

@Composable
fun TutorialScreen(onBack: () -> Unit, onOpenText: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("做一个自己的声音", onBack)

        Text(
            "用开源项目克隆一个音色，把文档念一遍，就能得到属于你的引导音频。全程离线，不花钱。",
            fontSize = 14.sp,
            lineHeight = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        OutlinedButton(
            onClick = onOpenText,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("引导原文 · 可跟读", fontSize = 14.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "第 3 步要贴的全文就在这里，睡前也可以直接照着念，不用听音频。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(20.dp))

        Step(
            1, "准备一段参考录音",
            "用手机录 10–25 秒你自己的声音：安静房间、正常语速、不要有背景音乐。推荐念这段话：“今天天气很好，我准备出门散步，顺便买一点水果回来。”"
        )
        Step(
            2, "在电脑上装 F5-TTS",
            "需要一台带独立显卡的电脑（4–6 GB 显存起步）。打开 GitHub 搜索“F5-TTS”，按 README 安装，或用社区整合包。"
        ) {
            TextButton(onClick = {
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/SWivid/F5-TTS"))
                    )
                }
            }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("github.com/SWivid/F5-TTS", fontSize = 13.sp)
            }
        }
        Step(
            3, "填文案、生成整段",
            "把《卧姿助眠内观操》全文贴进去，用刚才的录音做参考音色。句子之间要留停顿——在文案里用换行和“……”控制，或生成后在音频软件里补静音。建议总长 8–15 分钟。"
        )
        Step(
            4, "检查与导出",
            "试听一遍，确认语速够慢、停顿够长。导出为 mp3 / wav / m4a 均可。"
        )
        Step(
            5, "导入 App",
            "把文件放进手机任意文件夹，App 内「高级设置 → 自定义引导音频 → 导入声音包」选择该文件夹即可。导入后可以自己打书签、设停顿。"
        )

        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        Text("转码参数（可选，想压体积时用）", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text(
            "ffmpeg -i 你的录音.wav -ac 1 -ar 24000 -af \"loudnorm=I=-18:TP=-3:LRA=11\" -c:a libopus -b:a 40k my_voice.ogg",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = {
            clip.setText(
                AnnotatedString(
                    "ffmpeg -i 你的录音.wav -ac 1 -ar 24000 -af \"loudnorm=I=-18:TP=-3:LRA=11\" -c:a libopus -b:a 40k my_voice.ogg"
                )
            )
            copied = true
        }) { Text(if (copied) "已复制" else "复制命令", fontSize = 12.sp) }

        Spacer(Modifier.height(16.dp))
        Text(
            "没有显卡？可以用 CosyVoice 的在线体验额度，或让朋友帮跑一次。生成的音频一样能导入。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun Step(no: Int, title: String, body: String, extra: (@Composable () -> Unit)? = null) {
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$no",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(0.dp))
            Text(
                title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(body, fontSize = 14.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        extra?.invoke()
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("关于《卧姿助眠内观操》", onBack)
        Text(
            "好眠 v1.5 · 全离线运行，不联网、不收集任何数据",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(18.dp))
        Text(ORIGINAL_TEXT, fontSize = 14.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(30.dp))
    }
}

/** 高级设置：首页只留一个「开始睡眠」，其余功能都收在这里 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onNavigate: (Screen) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("高级设置", onBack)

        MenuRow("流程参数", "轮间间隔、循环轮数、总时长上限、渐弱", Screen.SESSION, onNavigate)
        MenuRow("自定义引导音频", "导入声音包、调整书签停顿", Screen.PACKS, onNavigate)
        MenuRow("自定义底噪", "导入与管理自己的背景声", Screen.NOISE, onNavigate)
        MenuRow("练习前四个提醒", "开始前值得记住的四件事", Screen.TIPS, onNavigate)
        MenuRow("睡眠日志", "查看、补记与导出 CSV", Screen.LOGS, onNavigate)
        MenuRow("使用教程", "做一个自己的声音", Screen.TUTORIAL, onNavigate)
        MenuRow("关于", "《卧姿助眠内观操》原文与依据", Screen.ABOUT, onNavigate)

        Spacer(Modifier.height(20.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        InfoLine("播放引擎", "双轨：人声 + 底噪，独立音量")
        InfoLine("后台播放", "前台服务保活，息屏继续")
        InfoLine("网络权限", "未申请，App 无法联网")
        InfoLine("版本", "1.5 (6)")
        Spacer(Modifier.height(20.dp))
        Text(
            "这是养生辅助练习，不是医疗手段，不能替代药物治疗失眠；严重或长期失眠请就医。音频素材由 AI 合成，仅用于个人放松练习；若身体不适请停止使用。",
            fontSize = 12.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun MenuRow(title: String, sub: String, target: Screen, onNavigate: (Screen) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onNavigate(target) }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
        }
        Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.outline)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}

@Composable
private fun InfoLine(k: String, v: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(k, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(v, fontSize = 13.sp)
    }
}

/** 原文页的行类型 */
private enum class PKind { TITLE, SUB, META, SECTION, STEP, BULLET, CAPTION, DIVIDER, PARA }

private data class PLine(val kind: PKind, val text: String)

/** 原文里用 ═ ─ 这类字符画分隔线，统一识别出来（忽略空白和 BOM 等不可见字符） */
private fun isDecoration(s: String): Boolean {
    val core = s.filterNot { it.isWhitespace() || it == '\uFEFF' || it == '\u200B' }
    return core.length >= 6 && core.all { it in "═─━=—-—_" }
}

/**
 * 把 assets/practice_text.txt 解析成可读的段落。
 * 原文用装饰线和缩进排版，直接塞进 Text 会很难看，所以按缩进判断层级，
 * 并把折行（缩进更深的续行）合并回上一条，避免一句话被拆成两段。
 */
private fun parsePractice(raw: String): List<PLine> {
    val out = mutableListOf<PLine>()
    var baseIndent = -1
    var lastKind = PKind.PARA
    val sectionRe = Regex("^[一二三四五六七八九十]+、")
    val stepRe = Regex("^\\d+\\.\\s*\\S")
    val markRe = Regex("^[①②③④⑤⑥⑦⑧⑨⑩]")

    for (rawLine in raw.lines()) {
        val line = rawLine.trimEnd()
        if (line.isBlank()) continue
        val trimmed = line.trim()
        val indent = line.length - line.trimStart().length

        when {
            isDecoration(trimmed) -> {
                if (out.lastOrNull()?.kind != PKind.DIVIDER) out += PLine(PKind.DIVIDER, "")
                baseIndent = -1
            }

            trimmed == "卧 姿 助 眠 内 观 操" || trimmed == "卧姿助眠内观操" -> {
                out += PLine(PKind.TITLE, "卧姿助眠内观操")
                lastKind = PKind.TITLE
            }

            trimmed.startsWith("——") -> {
                out += PLine(PKind.SUB, trimmed.removePrefix("——").trim())
                lastKind = PKind.SUB
            }

            trimmed.startsWith("【") -> {
                out += PLine(PKind.META, trimmed)
                lastKind = PKind.META
                baseIndent = indent
            }

            sectionRe.containsMatchIn(trimmed) -> {
                out += PLine(PKind.SECTION, trimmed)
                lastKind = PKind.SECTION
                baseIndent = -1
            }

            stepRe.containsMatchIn(trimmed) || markRe.containsMatchIn(trimmed) -> {
                out += PLine(PKind.STEP, trimmed)
                lastKind = PKind.STEP
                baseIndent = indent
            }

            trimmed.startsWith("·") -> {
                out += PLine(PKind.BULLET, trimmed.removePrefix("·").trim())
                lastKind = PKind.BULLET
                if (baseIndent < 0) baseIndent = indent
            }

            trimmed == "练习步骤与完整引导词" || trimmed == "练习要点提醒" || trimmed.startsWith("附：") -> {
                out += PLine(PKind.CAPTION, trimmed)
                lastKind = PKind.CAPTION
                baseIndent = -1
            }

            baseIndent >= 0 && indent > baseIndent &&
                (lastKind == PKind.BULLET || lastKind == PKind.STEP || lastKind == PKind.META) -> {
                val last = out.last()
                out[out.lastIndex] = last.copy(text = last.text + trimmed)
            }

            else -> {
                out += PLine(PKind.PARA, trimmed)
                lastKind = PKind.PARA
                baseIndent = indent
            }
        }
    }
    return out
}

@Composable
fun PracticeTextScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val lines = remember {
        runCatching {
            ctx.assets.open("practice_text.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
                .removePrefix("\uFEFF")
        }.getOrDefault("").let(::parsePractice)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("引导原文", onBack)
        Text(
            "睡前可以直接照着念，不必打开音频。念到哪一段走神了，从上一条接着念就行。",
            fontSize = 12.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(18.dp))

        SelectionContainer {
            Column {
                lines.forEachIndexed { idx, line ->
                    when (line.kind) {
                        PKind.DIVIDER -> {
                            if (idx > 0) Spacer(Modifier.height(22.dp))
                        }

                        PKind.TITLE -> {
                            Text(
                                line.text,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Light,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                        }

                        PKind.SUB -> {
                            Text(
                                line.text,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                        }

                        PKind.META -> {
                            Text(
                                line.text,
                                fontSize = 13.sp,
                                lineHeight = 21.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        PKind.CAPTION -> {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                line.text,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Spacer(Modifier.height(6.dp))
                        }

                        PKind.SECTION -> {
                            Spacer(Modifier.height(18.dp))
                            Text(
                                line.text,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        PKind.STEP -> {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                line.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 24.sp
                            )
                        }

                        PKind.BULLET -> {
                            Row {
                                Text("·", fontSize = 15.sp, color = MaterialTheme.colorScheme.outline)
                                Text(
                                    line.text,
                                    fontSize = 15.sp,
                                    lineHeight = 26.sp,
                                    modifier = Modifier.padding(start = 8.dp),
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }

                        PKind.PARA -> {
                            Text(
                                line.text,
                                fontSize = 15.sp,
                                lineHeight = 26.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

private const val ORIGINAL_TEXT = """卧姿助眠内观操

——10-15 分钟由表入里的深度放松，专为睡前设计

目标：彻底放松身心、释放当日压力、自然引导入睡
时长：约 10-15 分钟（可根据个人节奏调整）
最佳环境：躺在床上，盖好被子，灯光昏暗或关闭，房间安静，摘掉眼镜、手表、首饰等一切束缚物。

请闭上眼睛，舒适地躺好，跟随以下引导词进行（可自行朗读录音，或请家人轻声读给您听）。

第一部分：预备式——调息安神（约 2 分钟）
舒适仰卧：平躺于床上，双腿自然伸直，脚尖轻松向外打开。双臂放松放在身体两侧，掌心向上。头部摆正，下巴微收，让整个脊柱舒适地贴在床面上。
三次深长呼吸：用鼻子缓缓吸气……想象把宁静、平和的能量吸进身体，气息一直沉到小腹（丹田）。用嘴巴轻轻呼气，发出轻微的“嘘——”声，把一天的疲惫、紧张、杂念全部吐出去……再来一次，吸气更慢、更深……呼气更长、更轻……第三次，让呼吸变得像丝绸一样绵长柔软……很好，现在让呼吸自然，不刻意控制。

第二部分：动态内观——从头到脚逐层放松（约 5-8 分钟）
现在，我们像一台温柔的扫描仪，从头到脚慢慢“内观”每一个部位。意念移动得越慢越好。
头皮与面部：把注意力放在头顶……头皮完全松开，像被温暖的手轻轻抚平……额头舒展，所有皱纹都化开……眉头放松……眼窝放松，眼球轻轻向后沉……脸颊、鼻翼、嘴巴、下巴……上下牙齿微微分开，舌头软软地放在口腔底部……嘴角可以浮现一丝极轻的微笑……
颈部与双肩：颈部后侧完全交给枕头，不再用力……双肩慢慢融化，像冰块在温暖的阳光下化开……深深沉入床垫……（可极轻微耸一下肩，找到最舒服的位置后彻底放下）
双臂与双手：感受一股温暖的暖流，或一道柔和的光，从肩膀出发……流过上臂……肘关节……前臂……手腕……手掌……一直到十个指尖……手指微微发麻、发热，像蒲公英一样轻盈……
胸腔与背部：胸口随着呼吸自然起伏，只是静静地观察……整个后背从肩胛到腰部，都被床垫稳稳地托住，像被大地温柔地接住……
腹部与骨盆：（可把手轻轻放在小腹，感受它的起伏）吸气时小腹微微隆起……呼气时自然回落……这里变得柔软、温暖……骨盆像一碗安静的水，平稳地躺在床上……
双腿与双脚：暖流继续向下……从髋部流向大腿……膝盖……小腿……脚踝……脚底……脚趾……（可极轻柔地做一次：脚尖缓缓向回勾，感受小腿后侧轻轻拉伸，保持 3 秒……然后完全放下，体会那种沉沉的松弛感。左右脚可交替一次）

第三部分：静定归元——融入宁静（约 3-5 分钟）
全身沉浸：现在，把注意力从具体部位收回，扩散到整个身体……感受身体像一片羽毛、一朵云，轻盈地漂浮在宁静的夜空里……温暖、沉重又轻盈，全身都被深深的放松包裹……
聆听呼吸：把最后一点意识轻轻放在鼻尖……只需觉知呼吸一进一出……像微风拂过湖面，几乎察觉不到……如果有杂念飘过，没关系，像天上的云一样让它飘走，再轻轻回到呼吸……
安然入睡：接下来，您可以忘记所有的引导……让身体保持在这份深度的放松里……自然而然地……滑入甜美的睡眠……

练习要点提醒
慢是精髓：意念移动像蜗牛爬行一样，越慢越深入
不追求完美：走神非常正常，觉察到后温柔地带回来即可
动作极小：除了脚踝轻微勾伸，其余全部用“意念”完成，避免唤醒身体
每晚坚持：连续练习 7-14 天，您会发现入睡时间明显缩短，白天也更清醒专注

额外福利：如果你想做成录音版，这里是带停顿标记的脚本示例（每段后标注[停顿 X 秒]，用手机录音软件录制即可）：
第一部分开头：[深吸气，停顿 3 秒]
每个放松部位后：[停顿 5-10 秒，让意念沉浸]
结尾：[渐弱音乐淡出，停顿无限]

祝您今晚一躺就松，一闭眼就睡着，睡到自然醒 🌙✨"""
