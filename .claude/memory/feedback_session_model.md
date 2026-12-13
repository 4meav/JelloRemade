---
name: feedback-session-model
description: New sessions/agents must use Sonnet, or the integrator does the work itself
metadata:
  type: feedback
---
Every new session or agent the integrator launches must run on Sonnet (`model: "sonnet"`); otherwise do the work in the integrator session itself. Existing lanes keep running as they are.

**Why:** user instruction, 2026-12-11 14:15 PST (cost/resource control during the port).
**How to apply:** pass `model: "sonnet"` on every start_session / Agent call; if a task needs a stronger model, do it here instead of spawning.
