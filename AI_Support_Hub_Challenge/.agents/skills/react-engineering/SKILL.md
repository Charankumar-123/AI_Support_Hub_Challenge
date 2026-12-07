---
name: react-engineering
description: Implements and refactors React.js applications with sound component boundaries, hooks, state management, TypeScript where present, accessibility, performance, security, and production-grade UI practices.
---

# React Engineering

## Discovery
- Inspect package.json, framework/build tool, TypeScript settings, routing, state management, styling approach, API client, lint rules, and tests.
- Follow the existing stack. Do not migrate libraries as part of an unrelated feature.

## Design and implementation
- Prefer function components and focused, composable components. Keep UI views/screens under 300–500 lines with atomic component breakdown ($< 100$ lines per render method).
- Separate UI rendering, domain logic, API access, and state orchestration where useful.
- **Just-In-Time (JIT) Data Fetching & Layout Storming Prevention**:
  - **Eliminate Root Layout Storming**: Top-level layout wrappers and dashboard shells MUST NOT eagerly fetch domain datasets required only by secondary sub-views, child routes, or action modals. Limit root layouts to navigation, structural chrome, and active session context.
  - **Route-Scoped Lifecycle Fetching**: Sub-pages, nested views, and tabs must strictly own their data fetching lifecycles and fetch domain records only when mounted.
  - **On-Demand Modal & Drawer Hydration**: Modals, slide-out drawers, detail inspectors, and edit forms must hydrate detailed entity state on-demand (`isOpen === true`) by unique entity ID (`GET /api/v1/<resource>/{id}` returning `*DetailResponseDto`). Parent list/table components must pass lightweight `*SummaryResponseDto` rows and never pass bloated entity trees through props/context just to pre-populate dialogs.
  - **Client-Side Master & Reference Data Caching**: Cache low-volatility catalog and reference datasets (lookups, taxonomies, system configs) in client state (TanStack Query, SWR, Zustand, or dedicated cache utility) with a configurable TTL / `staleTime` (e.g., 5–15 minutes) to prevent redundant network roundtrips across route transitions.
- **Timezone & Universal Timestamp Handling**:
  - Convert local user dates/times to UTC ISO-8601 strings ending with `'Z'` (`.toISOString()` / `.toUtc()`) before sending request payloads.
  - Parse backend UTC strings and convert them to the local device timezone (`.toLocal()`) using a centralized formatting utility before displaying in the UI.
- **Input Debouncing & Environment Agnosticism**:
  - Debounce user input listeners (search bars, filters, infinite-scroll triggers, e.g., 300ms delay) to prevent API spam.
  - Source base URLs, API keys, and feature flags from centralized environment configurations—never hardcode `localhost` or static IPs.
- Use TypeScript types that model domain states and standard API response envelopes (`APIResponse<T>`, `PagedResponse<T>`) accurately.
- Keep effects for synchronization with external systems. Do not use effects to derive values that can be computed during render.
- Define stable dependencies, clean up subscriptions/timers/AbortControllers, and prevent stale async updates where applicable.
- Use controlled form state or the project's established form library; validate on client and server.
- Handle loading, empty, error, retry, and success states.
- Avoid unnecessary global state, prop drilling across large boundaries, duplicate sources of truth, and premature memoization.
- Use keys that represent stable identity. Avoid array indexes for reorderable lists.
- Avoid unsafe HTML injection. Do not store secrets in client bundles or treat client-side checks as authorization.
- Follow accessible semantic HTML, labels, focus handling, keyboard interaction, and reduced-motion preferences.
- Add error boundaries where they match the application architecture.

## Performance
- Diagnose before optimizing.
- Check bundle size, expensive rendering, list size, network waterfalls, caching, and unnecessary requests.
- Use lazy loading, memoization, virtualization, or code splitting only when justified.

## Verification
Run available format/lint, typecheck, relevant unit/component tests, and production build. Report commands and outcomes accurately.
