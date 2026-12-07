---
name: flutter-engineering
description: Builds polished Flutter and Dart applications with maintainable widget composition, state management, navigation, responsive layouts, accessibility, platform integration, and reliable tests.
---

# Flutter Engineering

## Discovery
Inspect pubspec.yaml, Dart/Flutter versions, folder structure, navigation, state-management approach, theme, API layer, platform targets, lints, and tests. Follow established project choices.

## Architecture
- Keep widgets focused on presentation; move domain logic and data access into appropriate layers. Keep UI views/screens under 300–500 lines with atomic widget breakdown ($< 100$ lines per `build` method).
- Use immutable models and clear state transitions where practical; make JSON deserializers defensive against missing or null fields (`??`).
- Follow the project's state management solution; do not introduce another without a reason.
- Separate API clients, repositories, domain logic, and UI when the project complexity justifies it.
- **Just-In-Time (JIT) Data Fetching & Layout Storming Prevention**:
  - Do not eagerly fetch secondary sub-route or modal datasets inside root navigation shells.
  - Scope data fetching to the specific screen or active tab lifecycle, and hydrate detail screens/bottom sheets by entity ID (`GET /api/v1/<resource>/{id}`) when opened.
  - Cache low-volatility reference/master catalogs in memory with a TTL to avoid redundant calls on navigation.
- **Timezone & Universal Timestamp Handling**:
  - Convert local `DateTime` objects to UTC ISO-8601 strings (`.toUtc().toIso8601String()`) before sending request payloads.
  - Parse backend UTC timestamps and convert to the local device timezone (`.toLocal()`) via a centralized formatting utility before rendering in widgets.
- Model loading, success, empty, and failure states explicitly.
- **Resource Disposal (Memory Leak Prevention)**: Explicitly dispose every controller and subscription (`TextEditingController`, `AnimationController`, `ScrollController`, `FocusNode`, `StreamSubscription`, `VideoPlayerController`, WebRTC/LiveKit room listeners) in `dispose()`, and check `mounted` before updating state after async gaps.
- **Environment Agnosticism & Security**: Store base URLs, ports, API keys, and feature flags in centralized environment configurations (`--dart-define` / env config)—never hardcode `localhost`, static IPs, or secrets in widget code; enforce authorization on the backend.

## UI/UX
- Define a coherent ThemeData/ColorScheme, typography, spacing, shapes, and component conventions.
- Avoid default-looking screens assembled from unstyled widgets. Refine hierarchy, density, alignment, iconography, and meaningful states.
- Support small and large screens, orientation changes where relevant, safe areas, keyboard behavior, and platform conventions.
- Use semantic labels, adequate touch targets, focus/keyboard support, and accessible contrast.
- Use animations only when they clarify state or improve perceived continuity; respect reduced-motion settings where practical.

## Performance and reliability
- Use const widgets where appropriate, stable keys, lazy lists (`ListView.builder` / `SliverList`) for paginated collections, and efficient rebuild boundaries.
- **Input Debouncing**: Debounce user input listeners (search bars, filter fields, infinite-scroll pagination triggers, e.g., 300ms delay) to prevent API spam.
- Avoid expensive work in `build` methods.
- Handle network timeouts, retries with limits, cancellation (`CancelToken`) where possible, and offline/error states.
- Follow null safety and Dart lints.

## Verification
Use dart format, flutter analyze, relevant unit/widget/integration tests, and flutter build for the requested target when available. State clearly what was and was not run.
