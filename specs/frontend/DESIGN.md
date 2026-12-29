# Frontend design

A single column for placing an order and watching it. Quiet paper background, ink text, one brass action. No photographs and no dashboard charts.

## 1. Frame

* Content column max **40rem**, centered, page padding **1.5rem**.
* Header wordmark **Orders**. One line under it: “Place an order. Status updates on its own.”
* Form card, then the status card. The status card is hidden until the first **202**.
* Corners **8px**. One hairline border. No glow.

## 2. Color and type

| Token | Value | Use |
| --- | --- | --- |
| `--paper` | `#f6f1e8` | Page |
| `--paper-raised` | `#fffaf3` | Cards |
| `--ink` | `#1c1915` | Text |
| `--ink-soft` | `#5c564c` | Secondary text |
| `--line` | `#e4d9c8` | Borders |
| `--brass` | `#9a6b3f` | Submit button and focus ring |
| `--brass-ink` | `#fffaf3` | Text on the brass button |
| `--danger` | `#8f2d2d` | Problem `detail` |
| `--ok` | `#2f5d50` | Terminal success (`COMPLETED`, `REFUNDED`) |

* Headlines: **Fraunces**.
* UI and body: **Source Sans 3**.
* Inputs and the button share height about **3rem**. Focus ring **2px** brass.
* `FAILED` and `CANCELLED` use `--danger`. `PENDING`, `RESERVED`, `PAID`, `FULFILLING`, and `REFUNDING` use `--ink`.

Respect `prefers-reduced-motion`.

## 3. Status line

Show the status word and the `orderId`. Do not invent a progress percent. A terminal status stops the poll and leaves the last word on screen.
