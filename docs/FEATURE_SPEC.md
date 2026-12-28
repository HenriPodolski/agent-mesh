# Agent Mesh — Feature Specification (Android)

This document is the top-level specification index for **Agent Mesh** (`com.webjected.agentmesh`). Detailed requirements for each feature area and epic live in [`docs/specs/`](specs/).

## Feature & Epic Specifications

### Foundation & Experience
* [Product Overview, Design System & Platform Principles](specs/01-product-overview-and-design.md)
* [Conversational Workspace & Thread Management](specs/02-conversational-workspace.md)
* [Rich Response Blocks & Rendering](specs/03-rich-response-blocks.md)
* [Multimodal Attachments & Context Management](specs/04-attachments-and-context.md)

### Creative & Workspace Capabilities
* [Inline AI Image Generation & Editing](specs/05-image-generation.md)
* [Attached Device Folder Workspace (`AGENTS.md` & SAF Tools)](specs/06-attached-folder-workspace.md)

### Models & Inference
* [Model Routing & Cloud AI Providers (BYOK)](specs/07-byok-providers-and-routing.md)
* [On-Device Local Models (LiteRT-LM)](specs/08-on-device-local-models.md)

### Tools & Automation
* [MCP Client, Agentic Tool Loop & Built-in Tools](specs/09-mcp-client-and-tools.md)
* [On-Device WebView Browser MCP (`mcp://device.browser`)](specs/10-device-browser-mcp.md)
* [Planned Background Tasks & Tasks MCP](specs/11-planned-background-tasks.md)

### Platform, Security & Persistence
* [Settings Hub, Backups, About & Licensing](specs/12-settings-backups-about.md)
* [Security, Privacy & Safety Architecture](specs/13-security-and-privacy.md)
* [Core Data Schema (Room v6 & SettingsDataStore)](specs/14-data-schema.md)

## Related Documents
* [Visual & Interaction Prototype](design/agent_mesh_android_m3_prototype.html)
* [Manual Regression Plan](MANUAL_REGRESSION_PLAN.md)
* [Changelog](../CHANGELOG.md)
