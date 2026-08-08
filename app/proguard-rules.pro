# ===============================================================
# CrackMe - R8 / ProGuard Obfuscation Rules
# ===============================================================
# 目标：方法名/字段名全混淆 + Log剥离
# 全程使用 R8 自动实现，不破坏程序功能
# ===============================================================

# ===============================================================
# 1. 警告抑制（减少构建日志噪音）
# ===============================================================
-dontnote **
-dontwarn **

# ===============================================================
# 2. 混淆词典（让反编译后的代码难以阅读）
# ===============================================================
-packageobfuscationdictionary ConfusionDictionary.txt
-classobfuscationdictionary ConfusionDictionary.txt
-obfuscationdictionary ConfusionDictionary.txt

# ===============================================================
# 3. R8 高级混淆配置
# ===============================================================
# 对类名启用混合大小写，增加反编译阅读难度
-useuniqueclassmembernames
# Android 不需要预校验，跳过以减小体积
-dontpreverify

# ===============================================================
# 4. 核心保留规则（不破坏程序功能）
# ===============================================================

# 4a. 保留 MainActivity 类名不混淆
#     - 原因：AndroidManifest.xml 中通过全限定名引用
#     - 原因：JNI_OnLoad 使用 FindClass 查找此类
#     - allowobfuscation：仅保留类名，类内部成员允许重命名混淆
-keep,allowobfuscation class com.jiguro.deeparchive.crackme.MainActivity

# 4b. 保留所有 native 方法名不被混淆
#     - 原因：C++ 端通过 RegisterNatives 精确按方法名注册
#     - 签名必须完全匹配 Java 端的 native 声明
-keepclassmembers class com.jiguro.deeparchive.crackme.MainActivity {
    native <methods>;
}

# 4c. 保留静态初始化器（System.loadLibrary）
#     - 原因：R8 可能会重写 <clinit>，但不应该移除它
-keepclassmembers class com.jiguro.deeparchive.crackme.MainActivity {
    static void <clinit>();
}

# ===============================================================
# 5. 日志剥离（发布版去掉 Log 调用，隐藏调试信息）
# ===============================================================
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# ===============================================================
# 6. 防止移除无用属性的规则
# ===============================================================
# 保留必要的注解属性（R8 默认会移除一些）
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
# 混淆后统一源文件名为 "SourceFile"
-renamesourcefileattribute SourceFile

# ===============================================================
# 7. 额外混淆增强（让反编译工具更难分析）
# ===============================================================
# 允许 R8 重新排列代码以提高混淆效果
-allowaccessmodification
# 重写泛型签名以增加混淆
-keepattributes Signature
