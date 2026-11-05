# TM-171 visual evidence

Production builds captured in headless Chrome at 1280×900 and 375×900 (full-page PNGs), with reduced motion enabled. Static assets come from the actual portal build output; only API responses use synthetic fixtures. No real accounts, credentials or student data are used. External font/identity services are not required; system font fallbacks apply.

States: student home with no enrollments, with one enrollment, and with API error/retry; parent home with no children and with a linked child; identity registration with both student/parent hints.

The STUDENT fixture includes CLASSROOM_JOIN and OWN_PROGRESS_READ, matching the route guard. The original capture fixture omitted OWN_PROGRESS_READ and caused a login redirect loop; application authorization was not changed to obtain these images. Default avatars are served from core-service static resources.

All captures assert expected visible content and no horizontal document overflow. Visual inspection checks input/button spacing, heading hierarchy, guide wrapping and hint wrapping. These fixtures demonstrate rendering, not end-to-end authentication or authorization; backend regression tests provide that evidence.

Reproduce from the repository root after `pnpm build:web`:

```sh
npm install --prefix /tmp/tm171-visual playwright
NODE_PATH=/tmp/tm171-visual/node_modules PW_TEST_SCREENSHOT_NO_FONTS_READY=1 node .ui-evidence/capture.cjs
```

Chrome is expected at `/Applications/Google Chrome.app/Contents/MacOS/Google Chrome`. No dev server or database is needed for this capture.
