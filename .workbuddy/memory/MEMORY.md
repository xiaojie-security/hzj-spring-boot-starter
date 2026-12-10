# 项目长期约定

## Git 提交规范
- **每完成一个步骤就提交一次 git**，不留大块未提交变更；按逻辑步骤拆分提交（feat / test / docs / chore / fix）。
- `.gitignore` 中的 `test/` 已收窄为 `/test/`，各模块 `src/test/` 必须正常纳入版本控制。
- `.workbuddy/` 是 AI 工作日志，不纳入代码仓库提交。

## 构建与前置条件
- `hzj-common`、`playwright-spring-boot-starter` 均为本地构件，被依赖前需先 `mvn install`。
- Playwright Starter 使用纯 Provider 模式（对齐 wechat），无 `application.yml` 自动兜底，需用户提供 Static/Runtime 两个 Provider Bean。

## Playwright CDP 约定
- **CDP 端点只有一个出处：`PlaywrightStaticConfig.cdp`（启动期）**。`PlaywrightTaskOptions` 里不放任何选址字段。
- 模式与参数错配一律启动即失败：`CDP` 缺 `endpoint`、`LAUNCH` 多给 `endpoint` 都抛异常，禁止静默降级。
- 校验放在 `playwrightStaticConfig` 这个非惰性 Bean 里（`BrowserManager` 是 `@Lazy`，等它构造就晚了）。
- 多客户机不靠请求透传端点，而是上层会话表按 `sessionId` 解析回环端口，再构造 `CdpConfig`。
