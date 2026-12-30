# 混淆图恢复（DeobfuscateApp）

原生 Android 图片混淆与解混淆工具，基于 Kotlin、Jetpack Compose 与 Material 3 构建，兼容 Android 8.0+（`minSdk 26`，`compileSdk 35`）。

## 已实现功能

- **相册选图**：使用系统 Photo Picker（`ActivityResultContracts.PickVisualMedia`），Android 10+ 无需存储权限。
- **无损保存**：通过 `MediaStore` 将处理结果以 PNG 无损格式保存至 `Pictures/Unscramble`。
- **四种可逆算法**（后台 `Dispatchers.Default` 执行，支持「解混淆 / 混淆」双向切换）：
  1. **空间曲线置乱（Gilbert / Hilbert 广义曲线）**：常见「小番茄混淆」原理，支持自定义偏移比例（默认 `(sqrt(5)-1)/2`）。
  2. **方块置乱（Block Shuffle）**：自定义行列网格与随机种子。
  3. **行列置乱（Row/Column Shuffle）**：确定性随机种子行列逆置换。
  4. **Arnold 置乱（猫脸变换逆映射）**：支持迭代次数调节，非正方形图片可选自动居中裁剪或跳过。
- **对比预览**：生成结果后支持按住预览图快速查看原图对比。

## 使用 GitHub Actions 云端编译 APK

1. 将解压后的工程内容（包含 `.github/workflows/build-apk.yml`、`settings.gradle.kts`、`app/` 等）上传到你的 GitHub 仓库。
2. 推送到 `main` 或 `master` 分支会自动触发编译；也可以在仓库 **Actions** 页面选择 **Build Android Debug APK** 并点击 **Run workflow**。
3. 编译完成后，在对应运行记录的 **Artifacts** 中下载 `DeobfuscateApp-debug-apk`，解压即可得到 Debug APK。
