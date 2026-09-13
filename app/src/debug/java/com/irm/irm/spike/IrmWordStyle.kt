package com.irm.irm.spike

import android.os.Parcel
import android.os.Parcelable
import org.readium.r2.navigator.Decoration

/**
 * IRM-005 的自定义 `Decoration.Style`。
 *
 * 为什么必须自定义：Readium 的 `DecorationChange.javascript()` 是按
 * `decoration.style::class` 去 `HtmlDecorationTemplates` 里查模板的，
 * 而现成的 `Highlight` / `Underline` 会套上官方高亮/下划线样式，
 * 改变视觉与排版（违反验收项 A4）。自定义 Style 配一个**完全透明**的模板，
 * 才能既不改排版、又拿到官方的点击回调。
 *
 * `Decoration.Style` 继承 `android.os.Parcelable`，必须三件套齐全。
 * 本 Style 不携带任何数据，所以 writeToParcel 是空实现。
 */
class IrmWordStyle : Decoration.Style {

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) = Unit

    companion object CREATOR : Parcelable.Creator<IrmWordStyle> {
        override fun createFromParcel(source: Parcel): IrmWordStyle = IrmWordStyle()
        override fun newArray(size: Int): Array<IrmWordStyle?> = arrayOfNulls(size)
    }
}
