# Frontend tech stack

Module root: `frontend/`.

| Item | Choice |
| --- | --- |
| Node.js | 24 |
| React | 19 |
| TypeScript | 5.9 |
| Vite | 6 |
| Tests | Vitest and Testing Library |

## Allowed dependencies

`react`, `react-dom`, `@fontsource/fraunces`, `@fontsource/source-sans-3`.

Dev: `typescript`, `vite`, `@vitejs/plugin-react`, `vitest`, `jsdom`, `@testing-library/react`, `@testing-library/jest-dom`, `@testing-library/user-event`, and the `@types/react` packages that match React 19.

No UI kit, no data-grid, no chart library, no analytics SDK.

## Dev proxy

`vite.config.ts` proxies `/api` and `/actuator` to `http://localhost:8080`. The client calls relative URLs. Do not add a CORS filter on the backend for this client.
