<!-- TRELLIS:START -->
# Trellis Instructions

These instructions are for AI assistants working in this project.

This project is managed by Trellis. The working knowledge you need lives under `.trellis/`:

- `.trellis/workflow.md` — development phases, when to create tasks, skill routing
- `.trellis/spec/` — package- and layer-scoped coding guidelines (read before writing code in a given layer)
- `.trellis/workspace/` — per-developer journals and session traces
- `.trellis/tasks/` — active and archived tasks (PRDs, research, jsonl context)

If a Trellis command is available on your platform (e.g. `/trellis:finish-work`, `/trellis:continue`), prefer it over manual steps. Not every platform exposes every command.

If you're using Codex or another agent-capable tool, additional project-scoped helpers may live in:
- `.agents/skills/` — reusable Trellis skills
- `.codex/agents/` — optional custom subagents

Managed by Trellis. Edits outside this block are preserved; edits inside may be overwritten by a future `trellis update`.

<!-- TRELLIS:END -->

---

## 项目自定义约定（Trellis 托管块之外，`trellis update` 不会覆盖）

### Git 提交规范（AI 必须遵守）

草拟 commit message 前必须阅读 [.trellis/spec/vcs/git-commit-guidelines.md](.trellis/spec/vcs/git-commit-guidelines.md)；提交流程（分批计划、用户一次性确认、禁 amend/push、未识别脏文件处理）遵循 `.trellis/workflow.md` Phase 3.4。核心硬性规则：

- 格式：`<type>(<scope>): <subject>`，半角冒号 + 空格，subject 不加句号；type 仅限白名单 `feat / fix / refactor / perf / style / docs / test / ci / chore / revert / workflow / types / release / mod / wip`。
- body 最多 **4 条**要点、每条 **≤30 字**；验证压缩为 1 条真实结论；放不下的背景与细节写入 Trellis 任务工件，并用 footer `Task: <task-dir>` 关联。
- 只 `git add` 本次确认的文件路径；禁止 `git add -f .trellis/`；禁止提交 `target/`、`node_modules/`、密钥与本地敏感配置；未经用户当次明确要求不得 `git push`。
