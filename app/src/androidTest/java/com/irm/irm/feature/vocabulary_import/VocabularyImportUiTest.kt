package com.irm.irm.feature.vocabulary_import

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.irm.irm.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * IRM-012 UI 端到端（真机 AVD）：替代人工点按的真实机验证。
 *
 * 走真实 `MainActivity` → 底部导航到词汇页 → 用真实 `AppContainer` 的 repository（真 Room）。
 * 因此"预览→落库→列表回显→启用/停用→删除"每一步都是真的，不是 fake 编排。
 * 流程：进入词汇页 → 载入模板 → 预览出现且有效词条 > 0 → 填名 → 提交 → 列表出现（已启用）
 *       → 停用（标签变"已停用"）→ 删除 → 回到空状态。
 * 断言节点会等待其出现（Compose 测试的 fetchSemanticsNode 自带轮询），故无需手工 waitUntil。
 */
class VocabularyImportUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun happyPath_templateToDelete() {
        // 进入词汇页
        composeRule.onNodeWithText("词汇", substring = false, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("导入词表", substring = false, useUnmergedTree = true).assertIsDisplayed()

        // 载入模板 → 预览出现且含有效词条
        composeRule.onNodeWithText("使用示例模板", substring = false, useUnmergedTree = true).performClick()
        composeRule.onNodeWithText("预览", substring = false, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("有效词条", substring = true, useUnmergedTree = true).assertIsDisplayed()

        // 填名并提交（用 setText action 选中真正的输入框，而非浮动 label）
        composeRule.onNode(hasSetTextAction(), useUnmergedTree = true).performTextInput("UIList")
        composeRule.onNodeWithText("提交导入", substring = false, useUnmergedTree = true).performClick()

        // 列表出现，默认已启用（断言会等待节点出现）
        composeRule.onNodeWithText("UIList", substring = false, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("已启用", substring = false, useUnmergedTree = true).assertIsDisplayed()

        // 停用：标签变"已停用"
        composeRule.onNode(isToggleable()).performClick()
        composeRule.onNodeWithText("已停用", substring = false, useUnmergedTree = true).assertIsDisplayed()

        // 删除 → 回到空状态
        composeRule.onNodeWithText("删除", substring = false, useUnmergedTree = true).performClick()

        // 先断言"词表确实没了"，再断言空状态——顺序不能反。
        // 若只断言空状态文案，一旦删除其实没生效（列表里还有 UIList），
        // 同样会报 "not displayed"，就会把"删除失败"误判成"文案不匹配"。
        // 用 assertIsNotDisplayed 而不是"不存在"：本工程锁定的 compose ui-test 版本
        // 没有 assertDoesNotExist / fetchSemanticsNodes（编译期已验证）。
        // 语义等价性足够：若删除没生效，UIList 仍在列表里可见 → 这条先炸。
        composeRule.onNodeWithText("UIList", substring = false, useUnmergedTree = true)
            .assertIsNotDisplayed()
        // 空状态原文为 "还没有导入任何词表。点击上方按钮开始。"（strings.xml: vocab_no_lists），
        // 带操作提示后缀，故用前缀匹配而非全等。
        composeRule.onNodeWithText("还没有导入任何词表", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
    }
}
