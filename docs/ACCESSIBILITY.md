# Accessibility checks

The local wallet uses labeled form controls, named navigation, visible focus outlines, text status messages, alerts, reduced-motion styles and native modal dialogs. The [dialog helper](../frontend/src/ui.tsx) focuses a field on opening and restores the invoking control on dismissal when it remains mounted.

## Reproduce with a keyboard

1. Tab through login, toggle password visibility and submit an empty form. Check the validation alert.
2. Focus Refund on a completed payment. Open it and check focus on Refund amount in INR. Enter an invalid value and confirm that it stays open. Choose Go back and check focus returns.
3. Reopen and press Enter for a valid partial refund. Leave blank only when intentionally refunding the remaining balance.
4. Use Escape to close recipient selection and check the triggering control. Repeat at narrow widths with dark mode enabled.

## Evidence and limits

Edge automation submitted a partial refund with Enter and dismissed recipient selection with Escape. At 320, 375, 390, 768, 1024, 1280, 1440 and 1920 CSS pixels the overview document and open recipient dialog had no measured horizontal overflow. Vitest covers refund focus, cancellation, validation and duplicate activation. See [captures](GALLERY.md).

These checks do not establish WCAG conformance. Screen reader testing, contrast auditing, forced colors, high zoom, mobile touch devices, the admin journey and all error permutations still need manual review.
