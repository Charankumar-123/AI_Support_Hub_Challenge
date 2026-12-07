---
name: premium-ui-ux
description: Designs and implements distinctive, premium, production-quality interfaces for React.js and Flutter, with deliberate visual direction, refined color grading, typography, responsive layouts, accessibility, and non-generic UI.
---

# Premium UI/UX Engineering

## Goal
Create interfaces that feel intentionally designed by a human product design team for the specific business domain—never like a generic AI-generated dark-mode template.

## Before designing
1. Identify product type, audience, platform, key user journey, brand tone, and primary action.
2. Separate **Business/Buyer Experience** from **Developer/Technical Reference**:
   - **Business & Marketing Pages (`/`, `/pricing`, `/onboarding`)**: Speak strictly to business buyers, operations leaders, and support executives. Highlight customer experience, operational outcomes, cost predictability, safety/approval controls, and industry use cases. Never leak internal database schema names (`tenant_<id>`), gRPC ports, `ThreadLocal`, or `traceId` hashes onto business-facing pages.
   - **Developer & Integration Hub (`/developers`)**: Isolate code snippets (`@SupportAction`), SDK setup, webhook signatures, and architecture diagrams into a dedicated developer section.
3. Inspect existing screens, design tokens, component library, fonts, assets, and responsive conventions.
4. Choose a coherent art direction tailored to the product:
   - For B2B Enterprise SaaS & Customer Operations (**AegisOrchestrate / AI Support Hub**): use **Warm Editorial Enterprise Light** — warm paper/alabaster canvas (`#FAF9F6` / `#F8FAFC`), crisp white structural surfaces (`#FFFFFF`), hairline stone borders (`#E5E7EB`), deep ink typography (`#0F172A`), muted slate body copy (`#475569`), authoritative ink/cobalt primary actions (`#0F172A` / `#1D4ED8`), and forest emerald (`#047857`) for verified states. Reserve dark surfaces (`#0F172A`) strictly for embedded code editors or optional contrast callouts.

## Visual quality rules (Anti-AI-Slop Guardrails)
- **Never default to "AI Dark Mode"**: Do not build whole apps in `bg-slate-950` with glowing translucent pills (`bg-blue-500/10 border-blue-500/30`), neon badges, or dark gradient cards.
- Use a restrained, high-contrast light palette with clear roles: background (`#FAF9F6`), surface (`#FFFFFF`), subtle surface (`#F3F4F6`), primary text (`#0F172A`), secondary text (`#475569`), muted text (`#64748B`), primary action (`#0F172A` or `#1D4ED8`), border (`#E5E7EB`), success (`#047857`), warning (`#B45309`), and error (`#B91C1C`).
- Avoid randomly mixing gradients, neon accents, and unrelated saturated colors. Do not make cards or backgrounds gradient-filled.
- Use typography with clear editorial hierarchy: expressive, tight-tracking headlines (`Plus Jakarta Sans` / `Inter`), comfortable reading measure (`60–70ch`), consistent weights, and clean tabular numbers (`tabular-nums`) for pricing and metrics. Avoid excessive all-caps monospace labels on business screens.
- Use whitespace, alignment, grouping, and asymmetric editorial grids intentionally. Avoid putting every element inside a boxed card.
- Prefer meaningful iconography and realistic business conversation previews over decorative icons or raw JSON dumps on business pages.
- Provide complete loading, skeleton, empty, success, validation, error, disabled, and permission-denied states.
- Avoid excessive blur, glassmorphism, heavy drop shadows, floating neon pills, and animated decoration.
- Ensure keyboard navigation, visible focus, semantic structure, touch target sizes, and accessible contrast.
- Build responsive layouts for narrow and wide viewports; do not merely shrink desktop layouts.

## Required implementation workflow
1. Inspect the app and identify existing UI primitives.
2. Propose a short visual direction and token set when design decisions are substantial.
3. Build reusable primitives only where they improve consistency.
4. Implement the real user flow, including states, resilient error handling, and validation—not just a static mockup.
5. Run the available lint, type checks, tests, and build.
6. If browser/device preview is available, inspect the result at multiple sizes and fix visible defects.

## Do not
- Default to dark themes with glowing neon borders or developer telemetry on business landing pages.
- Mix technical implementation jargon into executive/buyer value propositions.
- Rebuild the entire design system without need.
- Introduce a new UI framework or font dependency without checking project constraints.
- Use color alone to communicate state.
- Claim the interface was visually verified if no preview was inspected.
