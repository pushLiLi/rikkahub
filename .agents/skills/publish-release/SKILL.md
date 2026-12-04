# Skill: Publish Release

请基于git log生成更新日志，然后打 tag 触发 CI 构建发布。

构建和上传由 `.github/workflows/release.yml` 完成：推送 `x.y.z` 或 `x.y.z.w` 格式的 tag（不带 v）后，CI 会校验 tag 与 `versionName` 一致，
构建 GitHub 渠道 arm64 APK 和 mapping 压缩包，建一个附带 `rikkahub-<版本号>-arm64-v8a.apk` 和 `mapping-<版本号>.zip` 的**草稿** Release。
本仓库只发 GitHub，不发布到 Google Play，本地不需要构建或上传 APK。

## 更新日志

- 查看从上一次release tag到当前commit的修改
- 总结更新内容并生成更新日志, BUG修复和UI调整尽可能合并，确保总更新日志条目数量不超过 10条
- 日志中避免出现技术名词
- 每条只写一句话，说清核心功能即可；不要附带同一功能的次要行为、交互细节或提示类改动（如「多张图片左右滑动切换」「为空时显示提示并可跳转设置」），这些直接省略
- 功能条目中文不超过 20 个字，英文同样简短；合并的 BUG 修复/UI 调整条目可以例外，但只列问题本身

使用以下格式:

```markdown
更新内容:

- xxx
- xxx

Updates:

- xxx
- xxx
```

(双语更新日志)

更新日志生成完后，请求用户确认更新日志是否合理，等到用户确认后再继续。

## 流程

1. **检查版本号**：读取 `app/build.gradle.kts` 里的 `versionName` 和 `versionCode`。`versionName` 不能和已有 tag 重复，
   `versionCode` 必须比上一个版本大。不满足就请用户先升版本号，不要自作主张修改。
2. **检查代码已推送**：工作区干净，且当前 HEAD 已经在 `origin/master` 上（`git fetch origin` 后本地不显示 ahead）。
   tag 打在未推送的提交上，CI 构建出来的就不是用户以为的那份代码。
3. **生成更新日志**，和用户探讨确认。
4. **打 tag 并推送**：推送 tag 会触发构建，推送前向用户确认。
   ```bash
   git tag <版本号>
   git push origin <版本号>
   ```
5. **等待 CI**：用 `gh run list -R pushLiLi/rikkahub --workflow release.yml` 找到这次运行，再
   `gh run watch <run-id> -R pushLiLi/rikkahub --exit-status` 等它结束。
   - 失败时用 `gh run view <run-id> -R pushLiLi/rikkahub --log-failed` 查原因并告诉用户；
     修好后用 `gh run rerun <run-id> -R pushLiLi/rikkahub --failed` 重跑，不要删 tag 重打。
   - 版本号检查失败说明 tag 和 `versionName` 不一致，和用户商量是删掉 tag 重打还是改版本号。
6. **填写更新日志**：确认草稿 Release 上已有 APK 和 mapping zip，然后把确认过的更新日志写进草稿：
   ```bash
   gh release edit <版本号> -R pushLiLi/rikkahub --notes-file <日志文件>
   ```
7. **发布**：向用户确认后发布草稿：
   ```bash
   gh release edit <版本号> -R pushLiLi/rikkahub --draft=false --latest
   ```
8. **提醒**：Release 说明里的 mapping 用于崩溃反混淆，解压后执行 `retrace mapping-<版本号>.txt stacktrace.txt`。

## 前置条件（只需配一次）

`.github/workflows/release.yml` 依赖三个仓库 secret：

- `KEY_BASE64`：签名 keystore 的 base64（CI 还原成 `app/app.key`）
- `SIGNING_CONFIG`：`local.properties` 内容，其中 `storeFile` 必须是 `app.key`（相对 app 模块目录解析，
  写成 `app/app.key` 会变成 `app/app/app.key` 而找不到文件）
- `GOOGLE_SERVICES_JSON`：`google-services.json` 内容（插件必需；仓库里只有被 ignored 的 dummy，缺了会在
  `:app:processGithubReleaseGoogleServices` 失败）

配置方法（本机已有 keystore 时）：

```bash
base64 -w0 ~/.android/debug.keystore | gh secret set KEY_BASE64 -R pushLiLi/rikkahub
printf 'storeFile=app.key\nstorePassword=android\nkeyAlias=androiddebugkey\nkeyPassword=android\n' \
  | gh secret set SIGNING_CONFIG -R pushLiLi/rikkahub
cat app/src/release/google-services.json | gh secret set GOOGLE_SERVICES_JSON -R pushLiLi/rikkahub
```
