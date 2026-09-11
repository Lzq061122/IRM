# IRM-001: release 构建规则。
# 原则：默认保留规则最小化；具体 keep 规则由引入依赖的派单自行补充。

# kotlinx.serialization：保留 @Serializable 类的伴生序列化器与 value class 构造签名。
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn kotlinx.serialization.**

# 崩溃栈保留行号，便于真机 smoke test 定位（不含书名/正文，见规格 P 节隐私策略）。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 禁止在 release 打印日志（IRM-024 会统一错误映射，此处先兜底）。
-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
}
