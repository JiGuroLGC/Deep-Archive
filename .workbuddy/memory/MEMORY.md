---
summary: "CrackMe 项目长期记忆"
---

# MEMORY.md

## 混淆改造 (2026-05-16)

### C++ 关键变更
- 使用 `RegisterNatives` 替代 JNI 命名约定，仅 `JNI_OnLoad` 为导出符号
- 删除所有 `__android_log_print` / LOG 调用，禁用 Log 泄漏
- 编译标志 `-fvisibility=hidden` 隐藏非导出符号
- CMakeLists.txt 移除 `log` 库链接

### Java 关键变更
- AGP 升级至 7.4.2，启用 R8 `minifyEnabled true`
- ProGuard 规则包含词典混淆 + Log剥离
- `-assumenosideeffects` 剥离 Java 层 Log
- **注意**: `-encryptstrings` 不被 AGP 8.1.0 的 R8 版本支持，如需字符串加密需源码级处理

### Java R8 混淆详情 (2026-05-16 补充)
- **`app/build.gradle`**: `minifyEnabled false` → `true`，使用 `proguard-android-optimize.txt`
- **`app/proguard-rules.pro`**: 完整重写
  - 混淆词典 `ConfusionDictionary.txt`（800+ 短词）
  - `-keep,allowobfuscation class MainActivity`：保留类名
  - `-keepclassmembers native <methods>`：保留所有 native 方法
  - `-assumenosideeffects android.util.Log`：编译时剥离 Log
  - `-allowaccessmodification` + `-useuniqueclassmembernames` 增强混淆
- **注意**: `-encryptstrings` 不被 AGP 8.1.0 的 R8 版本支持，已移除。如需字符串加密需源码级处理
- **构建**: `./gradlew assembleRelease` 生成 R8 全量混淆 APK

## 全屏黑边修复 (2026-05-16)

- **问题**: `FLAG_FULLSCREEN` 虽然隐藏了状态栏，但没有设置布局标志让内容延伸到状态栏背后，导致顶部出现黑色区域
- **修复**: 在 `super.onCreate(savedInstanceState)` 之后调用 `getWindow().getDecorView().setSystemUiVisibility()`，添加 `SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | SYSTEM_UI_FLAG_LAYOUT_STABLE`
- **注意**: 不要使用 `getInsetsController()` API，部分设备上 `getInsetsController()` 可能返回 null 导致闪退。`SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN` 从 API 16 起可用，兼容所有 Android 版本

## 声明页 + 入场动画 + 首次启动 (2026-05-16)

### 新增功能
- **声明页 (`showDisclaimer`)**: 首次打开软件时全屏黑色渐显4条免责声明文本，停留2秒后渐隐
- **入场动画 (`prepareMainEntrance` + `startMainEntrance`)**: 覆盖层移除前先隐藏所有子元素（alpha 0 + translationY 18dp），移除后从上到下依次渐显+上滑浮现，每个间隔80ms，形成瀑布流效果
- **首次启动判断**: 使用 `SharedPreferences("deep_archive_prefs")` 的 `first_launch` 键，非首次跳过声明页直接进入主页+BGM+开机序列
- **弹窗延迟**: 声明页文字渐隐后再等300ms弹出 `showHelpDialog`
- **动画等待**: 使用 `entranceAnimationComplete` 标记，开机序列（startBootSequence）和 UI 锁定（按钮置灰）都会等入场瀑布流动画全部完成后再执行

### 方法/字段变更
- `showDisclaimer(rootLayout)` → `showDisclaimer(rootLayout, SharedPreferences prefs)`
- 新增 `prepareMainEntrance()` → 先调用 `setUILocked(true)` 锁定按钮，然后 `resultText.setText("")` + `stopCursorBlink()` 清空终端，再遍历 mainLayout 子元素，跳过 topSpacer，其余设 alpha 0 + translationY 18dp（验证按钮也参与隐藏+浮现）
- 修改 `startMainEntrance()` → 所有子元素（除 topSpacer）全部参与80ms间隔瀑布流，验证按钮浮现到 alpha 0.5（置灰），其余到 1.0。完成后设 `entranceAnimationComplete=true` 再启动 CRT
- 新增字段 `entranceAnimationComplete` → 防止开机序列与入场动画重叠
- 新增字段 `topSpacer` → 从局部变量提升为字段，供 prepareMainEntrance/startMainEntrance 做跳过判断
- `initSound()` 不再自动调用 `bgmPlayer.start()`

### 启动流程
```
首次:  onCreate → showDisclaimer → [文字渐显→停留→渐隐] 
       → prepareMainEntrance() → removeView(overlay) 
       → startMusic() + startMainEntrance(瀑布流浮现) 
       → 延迟300ms → showHelpDialog(任务简报)
       → [关闭] → 等待 entranceAnimationComplete → startBootSequence(按钮置灰+打字)

非首次: onCreate → startMusic() + prepareMainEntrance() 
       → startMainEntrance(瀑布流浮现)
       → 等待 entranceAnimationComplete → startBootSequence(按钮置灰+打字)

## 假Flag图片手势修复 (2026-05-16)

- **问题**: `imageView` 的 `onTouch` 对 `ACTION_DOWN` 返回 `false`，Android 将触摸序列交由底层 `overlay` 处理，导致长按后拾手时 `overlay.onClick` 也被触发，保存图片的同时关闭了对话框
- **修复**: 
  - `ACTION_DOWN` 返回 `true` → imageView 接管触摸序列，后续事件不再传给 overlay
  - `ACTION_UP` 短按 → 直接调用 `dismissRunnable.run()` 关闭对话框（不再依赖 overlay.onClick）
  - `ACTION_UP` 长按 → `isLongPress[0]==true` → 直接返回 true 吞掉事件，不触发 dismiss
- 触摸 overlay 空白区域仍可通过 overlay.onClick 关闭（不影响）
```
