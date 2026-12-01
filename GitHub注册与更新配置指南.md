# GitHub 注册 + 线上更新配置指南

这份指南分两步：① 注册 GitHub 并把项目传上去；② 在 App 里填地址启用线上更新。

---

## 第一部分：注册 GitHub

### 1. 注册账号

1. 打开浏览器访问 **https://github.com**
2. 点右上角 **Sign up**（注册）
3. 按提示填：邮箱、密码、用户名
   - 用户名建议用英文小写，比如 `nightmare-habit`
   - 这个用户名会出现在你的仓库地址里
4. 验证邮箱（去邮箱点确认链接）
5. 完成，免费账号足够用

### 2. 安装 Git（如果还没装）

你的电脑已经有 Git（`git version 2.55`），跳过这步。

### 3. 创建一个仓库（Repository）

1. 登录后点右上角 **+** → **New repository**
2. 填写：
   - Repository name：比如 `xm-habit`（英文，别用中文）
   - Description：随便写，如 "每周习惯追踪 App"
   - 选 **Private**（私有，别人看不到）或 Public（公开）
   - **不要**勾选 "Add a README file"（本地已有文件，保持空仓库）
3. 点 **Create repository**
4. 创建后会看到一段命令，类似：
   ```
   git remote add origin https://github.com/你的用户名/xm-habit.git
   git push -u origin main
   ```
   **先别急着复制**，看下一步的认证说明。

### 4. 配置认证（关键）

GitHub 从 2021 年起**不再支持账号密码推送**，必须用 Personal Access Token（个人访问令牌）：

1. 点右上角头像 → **Settings**
2. 左侧拉到底 → **Developer settings**
3. → **Personal access tokens** → **Tokens (classic)**
4. 点 **Generate new token** → **Generate new token (classic)**
5. 填写：
   - Note：比如 `android-push`
   - Expiration：选 90 days 或 No expiration
   - 勾选权限：**repo**（完整仓库权限，勾上会自动选子项）
6. 点底部 **Generate token**
7. **立刻复制**那串 `ghp_` 开头的字符——它只显示一次！

### 5. 推送项目

在 WorkBuddy 里跟我说"帮我推送到 GitHub，仓库地址是 XXX，token 是 YYY"，我会执行：

```bash
cd "E:/Projects/SevenGridV2"
git remote add origin https://github.com/你的用户名/xm-habit.git
git push -u origin main
```

推送时会弹窗要凭据：
- 用户名：填你的 GitHub 用户名
- 密码：**填刚才的 token**（不是账号密码）

> 注意：Windows 的凭据管理器可能会缓存旧密码导致失败。若失败，打开「控制面板 → 凭据管理器 → Windows 凭据」，删除 `git:https://github.com` 条目后重试。

---

## 第二部分：启用线上更新

推送完成后，还要**发布一个 Release** 才能更新：

### 1. 创建 Release（发布版本）

1. 打开你的仓库页面
2. 右侧点 **Releases** → **Create a new release**
3. 填写：
   - Tag version：`v1.14.1`（版本号，必须比 App 当前的 1.14.0 大）
   - Release title：随便写，如 "v1.14.1 更新"
   - Description：写这次更新了什么
4. 底部 **Attach binaries** → 把 `02_Output` 里的 `app-release-v1.14.1.apk` 拖进去
5. 点 **Publish release**

### 2. 在 App 里填地址

1. 打开 App → 设置 → **检查更新**
2. 在"GitHub 仓库"输入框填：`你的用户名/xm-habit`
   - 只填 `用户名/仓库名`，**不要**填完整网址
3. 点 **检查新版本**
4. 如果检测到新版本，点 **下载并安装**
5. APK 下载完成后，点通知栏的提示 → 系统弹出安装界面 → 点"安装"

---

## 常见疑问

**Q：为什么要 token？直接密码不行吗？**
A：GitHub 出于安全考虑，2021 年起禁止用密码推送代码。token 相当于"专用密码"，可以随时撤销。

**Q：Private 仓库能用更新吗？**
A：**不能**。App 匿名访问 GitHub API 读取的必须是 Public 仓库。所以如果要线上更新，仓库要选 Public（代码公开）。介意的话可以用后面的"自建 URL"方案。

**Q：能彻底静默安装吗？**
A：不能。Android 的安全机制要求用户确认安装，除非有 root 或系统签名权限。目前实现是"静默下载 + 点通知安装"。

**Q：Token 会存在哪里？**
A：token 只用于 git 推送时的认证，**不会写进项目文件、不会打包进 APK**。可以放心。

---

## 检查清单

- [ ] 注册 GitHub 账号
- [ ] 创建 Public 仓库（若要线上更新）
- [ ] 生成 Personal Access Token（勾 repo 权限）
- [ ] 把仓库地址和 token 给 WorkBuddy 执行推送
- [ ] 在 GitHub 创建 Release 并上传 APK
- [ ] App 设置页填 `用户名/仓库名`
- [ ] 点检查更新，验证能发现新版本
