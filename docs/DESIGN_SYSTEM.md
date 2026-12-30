# Flow design system

The [local stylesheet](../frontend/src/local.css) defines semantic surface, ink, muted, border, error and accent tokens. Navy grounds the balance panel. Emerald marks primary actions, positive amounts and selected navigation. Text and directional icons distinguish money in and out without relying on hue.

Use the system font stack with tabular figures. Format INR with en-IN grouping. Keep amount inputs as decimal strings and compare integer paise. Chart numbers are for display only.

Panels use a 20 px gap and radius on desktop, smaller spacing on compact screens and subtle shadows. The grid stacks at 1120 px. Navigation switches at 900 px. At 600 px filters stack and the ledger wraps. Use these media query boundaries in the shared stylesheet.

[Shared UI](../frontend/src/ui.tsx) supplies SVG icons, status text, dialogs, copy actions, request states and pagination. Prefer labeled native controls. Use a confirmation for irreversible actions. Persist only the theme preference under flow-theme. Keep the optional distributed client separate.
