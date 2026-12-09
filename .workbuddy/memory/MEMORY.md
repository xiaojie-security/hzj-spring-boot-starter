# 项目长期约定

## Git 提交规范
- **每完成一个步骤就提交一次 git**，不留大块未提交变更；按逻辑步骤拆分提交（feat / test / docs / chore / fix）。
- `.gitignore` 中的 `test/` 已收窄为 `/test/`，各模块 `src/test/` 必须正常纳入版本控制。
- `.workbuddy/` 是 AI 工作日志，不纳入代码仓库提交。

## 构建与前置条件
- `hzj-common`、`playwright-spring-boot-starter` 均为本地构件，被依赖前需先 `mvn install`。
- Playwright Starter 使用纯 Provider 模式（对齐 wechat），无 `application.yml` 自动兜底，需用户提供 Static/Runtime 两个 Provider Bean。
