# JustDraw — UX plan (draw fast, edit like Figma on phone)

## Goal
Make JustDraw the fastest way to sketch an app UI on a phone:
1. **Draw fast** with finger (primary path).
2. **Get editable primitives** from strokes (recognition).
3. **Edit comfortably like Figma, but mobile-first** (select/transform/align/layers/properties).

Constraints to keep: offline, no login/cloud, Kotlin + Compose, light/fast, Russian UI, phone-first.

## Product principles
- Drawing is the default action; never force blocks-first workflow.
- Recognition must feel helpful, not magical and irreversible.
- Editing uses familiar Figma mental model, but with thumb-sized controls and minimal chrome.
- Every destructive/ambiguous action must be recoverable (undo/toast).
- No desktop-Figma complexity (no auto-layout engine, constraints system, plugins, collaboration).

## Current codebase touchpoints (for implementation later)
- Main editor/layout: `app/src/main/java/com/justdraw/wireframe/ui/EditorScreen.kt`
- Canvas gestures/render/hit targets: `ui/CanvasView.kt`, `ui/Render.kt`, `ui/Geometry.kt`
- Recognition: `model/Recognizer.kt`
- Editor state/actions: `EditorViewModel.kt`, `model/Model.kt`, `data/ProjectStore.kt`
- Sheets/panels: `ui/Sheets.kt`, `ui/PagesOverview.kt`, `ui/Common.kt`
- Export: `ui/Export.kt`

## Phase 1 — Fast drawing loop (highest priority)

### 1.1 Recognition feedback + control
**Problem:** user sees result but not intent; wrong recognition breaks trust.
**Plan:**
- After stroke recognition, show a small transient chip near bottom/top-safe area (non-blocking): `Распознано: Прямоугольник/Линия/Овал/Многоугольник`.
- Chip actions: `Как нарисовано` (convert last recognized shape back to FREEHAND/polyline points) and `Отменить`.
- Keep drawing flow uninterrupted; chip auto-dismisses.
- Store last recognition metadata in UI state (shape id + recognized kind + original points) for one-step revert.

**Acceptance:**
- User can draw 10 shapes in a row without opening menus.
- Wrong recognition can be corrected in 1 tap without losing stroke.

### 1.2 Predictable tool behavior
**Problem:** mode switching cost is unclear.
**Plan:**
- Default tool = DRAW.
- After drawing, remain in DRAW (current behavior mostly OK) but keep created shape selected.
- Tap on shape in DRAW: select it (existing) but do not force mode surprise; show context bar.
- Add explicit visible mode indicator in top/left controls (already present by active state; make label/state clearer).
- Add quick toggle near draw tool: `Распознавать` / `Как рисунок` (expose existing `freehand` more directly).

**Acceptance:**
- New user understands current mode without trial/error.

### 1.3 Drawing quality
**Plan:**
- Keep smoothing/resampling; tune thresholds only with test strokes (do not overfit).
- Add optional “hold to draw freehand” gesture hint (not required).
- Improve line/arrow friendliness later (optional): detect line endpoints; arrows out of MVP unless cheap.

## Phase 2 — Figma-like editing, phone-first

### 2.1 Compact selection context bar
**Problem:** current `SelectionBar` is dense (many icon actions in one row), delete is too close.
**Plan:**
- Primary bar: `Дублировать`, `Свойства`, `Ещё`.
- `Ещё` (sheet/menu): На передний / На задний / Вперёд / Назад / Выровнять / Сгруппировать / Разгруппировать / Заблокировать / Скрыть / Удалить.
- Delete styled as destructive action, separated; after delete show snackbar `Удалено` + `Отменить`.
- Keep bar thumb-reachable (bottom), large hit targets (>=48dp touch area).

**Acceptance:**
- Common actions (duplicate/properties) are one tap.
- No accidental delete from cramped row.

### 2.2 Selection & transform ergonomics
**Plan:**
- Keep: tap select, marquee, drag, resize handles, smart guides, group enter by double-tap.
- Add multi-select affordance for touch: selection mode toggle or `Добавить к выделению` in context actions.
- Add duplicate-drag gesture (long-press selected object then drag creates duplicate) OR explicit duplicate button with offset.
- Make corner-radius handles more discoverable (hint on first rect selection / small label in properties).
- Add numeric nudge controls in properties (±1 / ±8 dp).
- Optional later: rotation handle (only if it doesn't clutter).

**Acceptance:**
- User can align and size a button/card without opening deep menus repeatedly.

### 2.3 Alignment & distribution (core Figma feel)
**Problem:** guides exist but no explicit align actions.
**Plan:**
- Add align actions for selection (1+ / 2+ / 3+): left/center/right, top/middle/bottom.
- Add distribute horizontally/vertically for 3+ items.
- Add same width/height for 2+ items.
- Expose in context `Ещё` and in Properties/Layers sheet.
- Use existing bounds/group bounds logic in `EditorViewModel`.

**Acceptance:**
- User can tidy a rough sketch into a clean layout in <30 seconds.

### 2.4 Layers/groups for phone
**Problem:** side panel can consume space; layer management needs to be simple.
**Plan:**
- Keep layers available, but prefer bottom sheet on phone (or adaptive: side on wide screens).
- Show type icon + name + lock/visibility + selection highlight.
- Actions: rename, duplicate, group/ungroup, delete, reorder.
- Keep group breadcrumb (`GroupPathChip`) prominent; one-tap exit to parent/canvas.

**Acceptance:**
- User can find and edit an overlapped element without precision tapping on canvas.

### 2.5 Quick properties (without heavy modal flow)
**Problem:** property edits are important but should be fast.
**Plan:**
- Keep full `PropertiesSheet` for detailed edits.
- Add quick row when selected: fill/stroke presets, stroke width, corner radius (for supported shapes), text size presets.
- Text editing: replace modal-only feel with live-edit bottom panel (text field + immediate canvas update) when feasible; minimum improvement: autofocus + larger field + preview.
- Add presets for wireframe text: Заголовок / Подзаголовок / Обычный / Подпись.

**Acceptance:**
- Changing text/color/radius takes seconds and preserves visual context.

## Phase 3 — Speed multipliers for app sketching

### 3.1 Faster block insertion (secondary path)
**Plan:**
- Rework `BlocksSheet` into categorized, searchable picker.
- Add categories: Базовое, Ввод, Списки, Навигация, Медиа.
- Add “Recent” and “Keep open to place multiple”.
- Add user-saved block/template (later).

### 3.2 Screen templates / flow
**Plan:**
- Template picker when creating new screen: Пустой, Логин, Список, Детали, Профиль, Настройки.
- Templates are local predefined shape groups (no network).
- Easy duplicate screen from pages row (not only overview).

### 3.3 Export/menu cleanup
**Problem:** export mixed with settings/destructive actions.
**Plan:**
- Split menu into: Проект/Экран, Холст, Экспорт, Опасные действия.
- Make Share PNG primary; PDF secondary.
- Confirm before `Очистить экран`.

## UX details / polish
- Onboarding: 3-step first-run hints (draw, zoom/pan, edit/group) dismissible.
- Empty states: explain disabled actions (“Сначала скопируйте экран”).
- Touch targets: minimum 48dp for icon actions; keep visual size compact where needed.
- Haptics (optional, subtle) on snap/recognition/delete.
- Snackbar undo for destructive actions (delete/clear).
- Keep Russian microcopy short and concrete.

## Non-goals (for now)
- Cloud sync/accounts/sharing backend.
- Real-time collaboration.
- Full Figma feature parity (auto-layout, constraints, component variants).
- Heavy animation/editor effects that hurt performance.

## Status (implemented in this pass)
- 1.1: плашка распознавания (`Распознано: …`), действия «Как нарисовано» и «Отменить», авто-скрытие.
- 1.2: быстрый переключатель `Распозн. / От руки` в обычном режиме и в zen.
- 2.1: компактная панель выделения (`Дублировать / Свойства / Ещё`), удаление с Undo-snackbar.
- 2.3: выравнивание по 6 осям, распределение H/V, одинаковая ширина/высота.
- 2.4: слои — компактная полоса + phone-friendly bottom sheet (`LayersSheet`), хлебные крошки групп, мультивыбор.
- 2.5: быстрая полоса свойств на холсте (цвета, толщина, радиус, размер текста), live-правка текста, пресеты.
- 3.1: поиск/категории/недавние/мульти-вставка в библиотеке блоков.
- 3.2: шаблоны экранов (Пустой, Вход, Список, Детали, Профиль, Настройки), дублирование экрана из строки экранов и обзора.
- 3.3: меню «Ещё» разделено на экраны/экспорт/холст/тему/проект/опасное; подтверждение очистки.
- Онбординг первого запуска (3 шага), фиксы Model/Recognizer/Export/PagesRow.
- Backlog: **бесконечный холст с фреймами** — новый режим «Холст с фреймами» в меню «Ещё»: все экраны (фреймы) на одном полотне, перетаскивание фреймов, зум/пан двумя пальцами, выбор фрейма, «Открыть» (в редактор), «Во весь экран» (zen), дублирование/переименование/сброс позиции/удаление, добавление фрейма из шаблонов; позиции фреймов сохраняются в документе. Экран/фрейм — по-прежнему единый объект `Page` с геометрией фрейма на холсте.
- Backlog: **3-режимное распознавание** — `Распозн.` (смешанный: распознавание с откатом в свободный контур), `Только фигуры` (принудительные примитивы), `От руки` (без распознавания); переключение тапом по чипу рядом с инструментом рисования (обычный и zen режимы) и явными пунктами в меню «Ещё», выбор сохраняется.

## Backlog (future ideas from user)
- ~~**Бесконечный холст + frames (как в Figma)**~~ — базовый режим реализован (см. Status): холст с фреймами, перетаскивание, зум/пан, открытие/полный экран, шаблоны, сохранение позиций. Дальше при желании: группировка/выравнивание фреймов, стрелки-связи между экранами, общий экспорт всего холста.
- ~~**Переключатель режима распознавания**~~ — реализован как 3 режима (см. Status).

## Suggested implementation order (small, verifiable increments)
1. **Recognition feedback chip + “keep as drawn”** (`EditorViewModel`, `EditorScreen/CanvasView`, maybe small model/UI state).
2. **Selection bar redesign + destructive action safety** (`EditorScreen`, `Sheets/Common`).
3. **Align/distribute actions** (`EditorViewModel`, UI entry points).
4. **Quick properties/text editing improvement** (`Sheets`, `EditorScreen`).
5. **Layers as phone-friendly panel + clearer group path** (`Sheets`, `EditorScreen`).
6. **Blocks picker speedups/templates** (`Sheets`, `ProjectStore/BlockDefs`).

## Validation checklist (manual, on emulator/device)
- Draw 20 strokes quickly: no mode confusion, recognition correction works in 1 tap.
- Build a 3-screen flow (login/list/details) in under 7 minutes.
- Select/move/resize/align/duplicate without precision frustration.
- Group/ungroup and enter/exit groups without getting lost.
- Export PNG/PDF works; destructive actions are recoverable.
- No regressions in save/load, undo/redo, zoom/pan, zen mode.
