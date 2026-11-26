# 目标留言实时化与已读回执 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 目标详情页的留言在对方停留时 3 秒内自动出现，并让发送者看到自己留言的 `未读` / `已读` 状态。

**Architecture:** 后端只在 `GoalNoteView` 透出已有的 `goal_note.read_at`，不改接口和 SQL。前端新增页面级同步器 `pages/goal/note-sync.js`，负责 3 秒轮询、按 id 合并、进入页面或收到新留言时批量标已读；`goal.js` 只保留生命周期和 `setData`，避免超过 300 行。

**Tech Stack:** Java 17 / Spring Boot 3.3 / JUnit 5 + Mockito + MockMvc；原生微信小程序 / 零依赖 `node:assert` 测试器。

## Global Constraints

- 不新增运行时依赖、不新增数据库迁移、不新增表。
- 后端接口仍统一返回 `R<T>`；DTO 用 record；时间用 `java.time`。
- 前端禁止页面里直接 `wx.request`，统一走 `utils/request.js`。
- 轮询只在目标详情页可见时运行；`onHide` / `onUnload` 必须停止。
- 轮询间隔 **3000 ms**；失败退避 **3000 → 6000 → 12000 ms**；成功后恢复 3000 ms。
- 已读判定：**对方进入目标详情页，或在页面内轮询到新留言，就算已读**；不要求滚动到具体某条。
- 留言时间：当天 `HH:mm:ss`，非当天 `MM-DD HH:mm:ss`。
- 只有自己写的留言显示 `未读` / `已读`；对方写的只显示时间。
- 已读接口保持“把该目标下别人写给我的未读留言全部标已读”，不改成按 id。
- 单个类 ≤ 300 行，单个方法 ≤ 50 行；轮询逻辑必须放 `note-sync.js`，不能塞进 `goal.js`。
- 提交前：后端 `mvn -q verify` 和 `node miniprogram/test/index.js` 都必须通过。

**本机后端命令（`docs/tools.md`，Maven 不在 PATH）：**

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
& "$env:TEMP\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd" -q verify
```

---

## File Structure

| 文件 | 动作 | 职责 |
|---|---|---|
| `backend/src/main/java/com/duotodo/dto/GoalNoteView.java` | 修改 | 透出 `readAt` |
| `backend/src/test/java/com/duotodo/service/GoalNoteServiceTest.java` | 修改 | 钉住 `readAt` 和现有已读逻辑 |
| `backend/src/test/java/com/duotodo/controller/GoalNoteControllerTest.java` | 新建 | 钉住接口 JSON 里的 `readAt` |
| `miniprogram/utils/format.js` | 修改 | 新增 `noteTimeLabel()` |
| `miniprogram/test/index.js` | 修改 | 注册时间格式与 `note-sync` 测试 |
| `miniprogram/config.js` | 修改 | 新增 `NOTE_POLL_INTERVAL_MS` |
| `miniprogram/pages/goal/note-sync.js` | 新建 | 轮询、合并、已读回执、页面 mixin |
| `miniprogram/test/note-sync.test.js` | 新建 | 同步器单测 |
| `miniprogram/pages/goal/goal.js` | 修改 | 接入同步器，去掉页面内轮询细节 |
| `miniprogram/pages/goal/goal.wxml` | 修改 | 气泡下显示时间 + 未读/已读 |
| `miniprogram/pages/goal/goal.wxss` | 修改 | 未读/已读颜色 |
| `miniprogram/test/goal.test.js` | 修改 | 钉住 WXML 里的已读文案 |
| `docs/API.md` | 修改 | 留言对象补 `readAt` |
| `docs/SPEC.md` | 修改 | 补实时刷新与已读语义 |

---

## Task 1: 后端透出 readAt

**Files:**
- Modify: `backend/src/main/java/com/duotodo/dto/GoalNoteView.java`
- Modify: `backend/src/test/java/com/duotodo/service/GoalNoteServiceTest.java`
- Create: `backend/src/test/java/com/duotodo/controller/GoalNoteControllerTest.java`
- Modify: `docs/API.md`
- Modify: `docs/SPEC.md`

**Interfaces:**
- Produces: `GoalNoteView(Long id, boolean mine, String content, LocalDateTime createdAt, LocalDateTime readAt)`
- Produces: JSON 字段 `readAt`，为空表示未读。

- [ ] **Step 1: 先写失败的服务层测试**

在 `GoalNoteServiceTest` 的 `bothSidesCanWrite` 里，`assertThat(view.mine()).isTrue();` 后面加一行：

```java
        assertThat(view.readAt()).isNull();
```

在 `listMarksDirection` 后面新增：

```java
    @Test
    @DisplayName("留言视图：带上 readAt，发送者才能看到已读状态")
    void listCarriesReadAt() {
        GoalNote other = note(1L, SUPERVISOR, "加油");
        other.setReadAt(NOW.plusMinutes(3));
        when(goalAccess.requireMember(OWNER, GOAL_ID)).thenReturn(goal());
        when(goalNoteMapper.selectList(any())).thenReturn(List.of(other));

        List<GoalNoteView> views = service.list(OWNER, GOAL_ID);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).readAt()).isEqualTo(NOW.plusMinutes(3));
    }
```

- [ ] **Step 2: 先写失败的接口测试**

新建 `backend/src/test/java/com/duotodo/controller/GoalNoteControllerTest.java`：

```java
package com.duotodo.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.GoalNoteView;
import com.duotodo.security.JwtService;
import com.duotodo.service.GoalNoteService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(GoalNoteController.class)
@Import(SecurityConfig.class)
class GoalNoteControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GoalNoteService goalNoteService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("留言列表：返回 readAt，发送者才能看到未读/已读")
    void listReturnsReadAt() throws Exception {
        when(goalNoteService.list(7L, 100L)).thenReturn(List.of(
                new GoalNoteView(12L, true, "加油",
                        LocalDateTime.of(2026, 11, 27, 21, 3, 5),
                        LocalDateTime.of(2026, 11, 27, 21, 4, 0))));

        mockMvc.perform(get("/api/v1/goals/100/notes")
                        .header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].readAt").value("2026-11-27T21:04:00"));
    }
}
```

- [ ] **Step 3: 运行测试，确认先失败**

在仓库根目录执行：

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
cd backend
& "$env:TEMP\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd" -q "-Dtest=GoalNoteServiceTest,GoalNoteControllerTest" test
```

预期：编译失败，包含 `cannot find symbol: method readAt()` 或 `constructor GoalNoteView ... cannot be applied to given types`。这就是红灯。

- [ ] **Step 4: 实现 DTO**

把 `backend/src/main/java/com/duotodo/dto/GoalNoteView.java` 改成：

```java
package com.duotodo.dto;

import com.duotodo.entity.GoalNote;
import java.time.LocalDateTime;

/**
 * 一条留言的视图。
 *
 * @param id        留言 id
 * @param mine      是不是当前用户写的（前端决定气泡左右）
 * @param content   内容
 * @param createdAt 时间
 * @param readAt    对方读过的时刻；为空 = 未读。仅 mine=true 时前端展示
 */
public record GoalNoteView(Long id, boolean mine, String content,
                           LocalDateTime createdAt, LocalDateTime readAt) {

    public static GoalNoteView of(GoalNote note, Long viewerId) {
        return new GoalNoteView(note.getId(), note.getAuthorId().equals(viewerId),
                note.getContent(), note.getCreatedAt(), note.getReadAt());
    }
}
```

- [ ] **Step 5: 运行测试，确认通过**

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
cd backend
& "$env:TEMP\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd" -q "-Dtest=GoalNoteServiceTest,GoalNoteControllerTest" test
```

预期：命令退出码为 0，输出 `BUILD SUCCESS` 或没有 FAIL；如果失败，先修到绿再继续。

- [ ] **Step 6: 更新文档**

`docs/API.md` 里两处留言对象补 `readAt`：

```markdown
GET    /goals/{goalId}/notes
  → data: [ { id, mine, content, createdAt, readAt } ]     // 按时间正序，段内双方都能看
  // readAt：对方读过的时刻；为空 = 未读
  // 前端只在自己写的留言上显示「未读 / 已读」

POST   /goals/{goalId}/notes
  body: { content }                   // 必填，≤ 255 字
  → data: { id, mine, content, createdAt, readAt }
```

`docs/SPEC.md` §3.1 在“未读数进 `/me/relations`”那条后面补：

```markdown
- 发送者能看到自己留言的「未读 / 已读」：`read_at` 有值即已读。
  对方打开目标详情页（或在页面内收到新留言）就算已读，不要求滚动到具体某条。
- 目标详情页在可见时轮询留言，对方的新留言无需刷新即可看到。
```

- [ ] **Step 7: 提交**

```powershell
git add backend/src/main/java/com/duotodo/dto/GoalNoteView.java backend/src/test/java/com/duotodo/service/GoalNoteServiceTest.java backend/src/test/java/com/duotodo/controller/GoalNoteControllerTest.java docs/API.md docs/SPEC.md
git commit -m "feat(goal): 留言返回已读时间"
```

---

## Task 2: 留言时间显示到秒

**Files:**
- Modify: `miniprogram/utils/format.js`
- Modify: `miniprogram/test/index.js`

**Interfaces:**
- Produces: `format.noteTimeLabel(value, now?) -> string`
  - 当天：`HH:mm:ss`
  - 非当天：`MM-DD HH:mm:ss`
  - `null` / 空串：`''`

- [ ] **Step 1: 先写失败测试**

在 `miniprogram/test/index.js` 的“时间戳截取成月-日 时:分”后面新增：

```javascript
test('留言时间：当天带秒，跨天带月日', function () {
  const format = require('../utils/format.js')
  const now = new Date(2026, 10, 27, 22, 0, 0)

  assert.equal(format.noteTimeLabel('2026-11-27T21:03:05', now), '21:03:05')
  assert.equal(format.noteTimeLabel('2026-11-26T21:03:05', now), '11-26 21:03:05')
  assert.equal(format.noteTimeLabel(null), '')
})
```

- [ ] **Step 2: 运行测试，确认先失败**

```powershell
node miniprogram/test/index.js
```

预期：`FAIL 留言时间：当天带秒，跨天带月日`，错误信息包含 `format.noteTimeLabel is not a function`。

- [ ] **Step 3: 实现 noteTimeLabel**

在 `miniprogram/utils/format.js` 的 `timeLabel` 后面新增：

```javascript
// 'YYYY-MM-DDTHH:mm:ss' → 当天 'HH:mm:ss'，跨天 'MM-DD HH:mm:ss'
function noteTimeLabel(value, now) {
  if (!value) {
    return ''
  }
  const normalized = String(value).replace('T', ' ')
  const date = normalized.slice(5, 10)
  const time = normalized.slice(11, 19)
  const today = dateKey(now || new Date()).slice(5)
  return date === today ? time : date + ' ' + time
}
```

并在 `module.exports` 里加：

```javascript
  noteTimeLabel: noteTimeLabel,
```

- [ ] **Step 4: 运行测试，确认通过**

```powershell
node miniprogram/test/index.js
```

预期：`83/83 通过`，其中包含新增的“留言时间：当天带秒，跨天带月日”。

- [ ] **Step 5: 提交**

```powershell
git add miniprogram/utils/format.js miniprogram/test/index.js
git commit -m "feat(goal): 留言时间显示到秒"
```

---

## Task 3: 前端轮询与已读回执

**Files:**
- Modify: `miniprogram/config.js`
- Create: `miniprogram/pages/goal/note-sync.js`
- Create: `miniprogram/test/note-sync.test.js`
- Modify: `miniprogram/test/index.js`
- Modify: `miniprogram/pages/goal/goal.js`

**Interfaces:**
- Produces: `noteSync.createNoteSync({ goalId, interval?, onNotes?, setTimeout?, clearTimeout? })`
  - 返回 `{ start, stop, pollOnce, merge, mergeOne, setNotes, getNotes, resetReadState, markReadIfNeeded }`
- Produces: `noteSync.mixin`
  - 提供 `initNoteSync(goalId, onNotes)`、`startNoteSync()`、`stopNoteSync()`、`onHide()`、`onUnload()`
- Consumes: `format.noteTimeLabel()`（Task 2）
- Consumes: `request.get/post`（现有 `utils/request.js`）

- [ ] **Step 1: 加轮询间隔配置**

在 `miniprogram/config.js` 的版本戳下面新增：

```javascript
// ── 目标留言轮询 ──────────────────────────────────────────────────────────
// 只在目标详情页可见时运行；对方的新留言最多等这么久就会出现。
const NOTE_POLL_INTERVAL_MS = 3000
```

并在 `module.exports` 里加：

```javascript
  NOTE_POLL_INTERVAL_MS: NOTE_POLL_INTERVAL_MS,
```

- [ ] **Step 2: 先写失败的同步器测试**

新建 `miniprogram/test/note-sync.test.js`：

```javascript
// 目标留言同步器：轮询、合并、已读回执都在这里，不依赖页面。
const assert = require('node:assert/strict')
const helpers = require('./helpers.js')
const noteSync = require('../pages/goal/note-sync.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

function note(id, mine, readAt) {
  return {
    id: id,
    mine: mine,
    content: '留言' + id,
    createdAt: '2026-11-27T21:0' + id + ':05',
    readAt: readAt || null
  }
}

function syncWith(setTimeoutFn, clearTimeoutFn) {
  return noteSync.createNoteSync({
    goalId: '100',
    onNotes: function () {},
    setTimeout: setTimeoutFn,
    clearTimeout: clearTimeoutFn
  })
}

function countReads(requests) {
  return requests.filter(function (r) {
    return r.url.indexOf('/notes/read') > 0
  }).length
}

test('留言同步：按 id 合并、排序，并生成时间文案', function () {
  const sync = syncWith()
  sync.setNotes([note(2, true)])
  sync.merge([note(1, false), note(2, true)])

  assert.deepEqual(sync.getNotes().map(function (n) { return n.id }), [1, 2])
  assert.ok(sync.getNotes()[0].timeText)
})

test('留言同步：出现别人的新留言时标一次已读，之后不重复', function () {
  const requests = []
  let serverNotes = [note(1, true)]
  helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/notes/read') > 0) {
      options.success({ data: { code: 0, data: null } })
      return
    }
    options.success({ data: { code: 0, data: serverNotes } })
  })

  const sync = syncWith()
  sync.setNotes(serverNotes)
  sync.resetReadState()

  return sync.markReadIfNeeded().then(function () {
    serverNotes = [note(1, true), note(2, false)]
    return sync.pollOnce()
  }).then(function () {
    assert.equal(countReads(requests), 1)
    return sync.pollOnce()
  }).then(function () {
    assert.equal(countReads(requests), 1)
  })
})

test('留言同步：轮询会更新已有留言的 readAt', function () {
  const requests = []
  let serverNotes = [note(1, true)]
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: serverNotes } })
  })

  const sync = syncWith()
  sync.setNotes(serverNotes)
  sync.resetReadState()

  return sync.markReadIfNeeded().then(function () {
    serverNotes = [note(1, true, '2026-11-27T21:05:00')]
    return sync.pollOnce()
  }).then(function () {
    assert.equal(sync.getNotes()[0].readAt, '2026-11-27T21:05:00')
  })
})

test('留言同步：发送返回的留言按 id 去重', function () {
  const sync = syncWith()
  sync.setNotes([note(1, true)])
  sync.mergeOne(note(1, true))
  assert.equal(sync.getNotes().length, 1)

  sync.mergeOne(note(2, true))
  assert.equal(sync.getNotes().length, 2)
})

test('留言同步：轮询失败不弹提示、不抛错', function () {
  const state = helpers.stubWx(function (options) {
    options.fail(new Error('network'))
  })
  const sync = syncWith()

  return sync.pollOnce().then(function () {
    assert.equal(state.toast, null)
  })
})

test('留言同步：stop 之后不再调度', function () {
  let scheduled = null
  let cleared = 0
  const sync = syncWith(
    function (fn) {
      scheduled = fn
      return 1
    },
    function () {
      scheduled = null
      cleared += 1
    }
  )

  sync.start()
  assert.equal(typeof scheduled, 'function')
  sync.stop()
  assert.equal(scheduled, null)
  assert.equal(cleared, 1)
})

module.exports = cases
```

- [ ] **Step 3: 注册测试文件**

在 `miniprogram/test/index.js` 的 `require('./goal.test.js')` 后面加：

```javascript
require('./note-sync.test.js').forEach(function (item) {
  cases.push(item)
})
```

- [ ] **Step 4: 运行测试，确认先失败**

```powershell
node miniprogram/test/index.js
```

预期：启动时直接失败，错误信息包含 `Cannot find module '../pages/goal/note-sync.js'`。

- [ ] **Step 5: 实现同步器**

新建 `miniprogram/pages/goal/note-sync.js`：

```javascript
// 目标留言的实时同步。
//
// 页面只负责把 notes 塞进 data；轮询、合并、已读回执都在这里，
// 避免 goal.js 继续膨胀，也方便脱离页面单测。
const config = require('../../config.js')
const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

const BASE_INTERVAL = config.NOTE_POLL_INTERVAL_MS
const MAX_INTERVAL = 12000

function createNoteSync(options) {
  const goalId = options.goalId
  const baseInterval = options.interval || BASE_INTERVAL
  const onNotes = options.onNotes
  const setTimeoutFn = options.setTimeout || setTimeout
  const clearTimeoutFn = options.clearTimeout || clearTimeout

  let notes = []
  let timer = null
  let running = false
  let delay = baseInterval
  let readMarked = false
  let readRetryAt = 0
  let readRetryDelay = baseInterval

  function notesUrl(suffix) {
    return '/api/v1/goals/' + goalId + '/notes' + (suffix || '')
  }

  function schedule() {
    if (!running || !goalId) {
      return
    }
    timer = setTimeoutFn(function () {
      pollOnce().then(schedule)
    }, delay)
  }

  function start() {
    stop()
    running = true
    delay = baseInterval
    schedule()
  }

  function stop() {
    running = false
    if (timer) {
      clearTimeoutFn(timer)
      timer = null
    }
  }

  function pollOnce() {
    if (!goalId) {
      return Promise.resolve()
    }
    return request
      .get(notesUrl(), null, { silent: true })
      .then(function (incoming) {
        delay = baseInterval
        merge(incoming || [])
        return markReadIfNeeded()
      })
      .catch(function () {
        // 轮询失败不弹错；退避后继续
        delay = Math.min(delay * 2, MAX_INTERVAL)
      })
  }

  function merge(incoming) {
    const before = notes
    const byId = {}
    let hasNewOther = false

    before.forEach(function (note) {
      byId[note.id] = note
    })
    incoming.forEach(function (note) {
      if (!byId[note.id] && !note.mine) {
        hasNewOther = true
      }
      byId[note.id] = formatNote(note)
    })

    const merged = Object.keys(byId)
      .map(function (id) { return byId[id] })
      .sort(function (a, b) { return a.id - b.id })

    notes = merged
    if (hasNewOther) {
      readMarked = false
    }
    if (changed(before, merged) && onNotes) {
      onNotes(merged)
    }
    return merged
  }

  function mergeOne(note) {
    return merge([note])
  }

  function markReadIfNeeded() {
    if (readMarked) {
      return Promise.resolve()
    }
    if (!notes.some(function (note) { return !note.mine })) {
      readMarked = true
      return Promise.resolve()
    }
    if (readRetryAt && Date.now() < readRetryAt) {
      return Promise.resolve()
    }

    return request
      .post(notesUrl('/read'), {}, { silent: true })
      .then(function () {
        readMarked = true
        readRetryAt = 0
        readRetryDelay = baseInterval
      })
      .catch(function () {
        readMarked = false
        readRetryAt = Date.now() + readRetryDelay
        readRetryDelay = Math.min(readRetryDelay * 2, MAX_INTERVAL)
      })
  }

  function setNotes(next) {
    notes = (next || []).map(formatNote)
  }

  function getNotes() {
    return notes
  }

  function resetReadState() {
    readMarked = false
    readRetryAt = 0
    readRetryDelay = baseInterval
  }

  return {
    start: start,
    stop: stop,
    pollOnce: pollOnce,
    merge: merge,
    mergeOne: mergeOne,
    setNotes: setNotes,
    getNotes: getNotes,
    resetReadState: resetReadState,
    markReadIfNeeded: markReadIfNeeded
  }
}

function formatNote(note) {
  return Object.assign({}, note, { timeText: format.noteTimeLabel(note.createdAt) })
}

function changed(before, after) {
  if (before.length !== after.length) {
    return true
  }
  for (let i = 0; i < after.length; i++) {
    if (before[i].id !== after[i].id) {
      return true
    }
    if ((before[i].readAt || '') !== (after[i].readAt || '')) {
      return true
    }
    if (before[i].content !== after[i].content) {
      return true
    }
  }
  return false
}

// 页面 mixin：生命周期、可见性、定时器的接线都放这里，
// goal.js 只负责 onLoad 里初始化一次。
const mixin = {
  initNoteSync: function (goalId, onNotes) {
    this.noteSync = createNoteSync({ goalId: goalId, onNotes: onNotes })
  },

  startNoteSync: function () {
    if (this._visible && this.noteSync) {
      this.noteSync.start()
    }
  },

  stopNoteSync: function () {
    this._visible = false
    if (this.noteSync) {
      this.noteSync.stop()
    }
  },

  onHide: function () {
    this.stopNoteSync()
  },

  onUnload: function () {
    this.stopNoteSync()
  }
}

module.exports = {
  createNoteSync: createNoteSync,
  mixin: mixin
}
```

- [ ] **Step 6: 运行同步器测试，确认通过**

```powershell
node miniprogram/test/index.js
```

预期：`89/89 通过`，其中包含新增的 6 条“留言同步”用例。

- [ ] **Step 7: 接入目标详情页**

修改 `miniprogram/pages/goal/goal.js`：

顶部 require 增加（`config` 只被 `note-sync.js` 使用，页面里不要再引）：

```javascript
const noteSync = require('./note-sync.js')
```

`Page({` 改成：

```javascript
Page(Object.assign({}, noteSync.mixin, {
```

文件末尾原来的 `})` 改成：

```javascript
}))
```

`onLoad` 改成：

```javascript
  onLoad: function (query) {
    var goalId = (query && query.goalId) || ''
    var self = this
    this._visible = false
    this.setData({ goalId: goalId })
    this.initNoteSync(goalId, function (notes) {
      self.setData({ notes: notes })
    })
  },
```

`onShow` 改成：

```javascript
  onShow: function () {
    this._visible = true
    this.load()
  },
```

`load` 改成：

```javascript
  load: function () {
    var self = this
    if (!this.data.goalId) {
      this.setData({ loading: false, failed: true })
      return Promise.resolve()
    }
    this.noteSync.stop()
    return Promise.all([
      request.get('/api/v1/goals/' + this.data.goalId),
      request.get('/api/v1/goals/' + this.data.goalId + '/notes')
    ])
      .then(function (results) {
        var goal = results[0]
        var notes = results[1] || []
        self.noteSync.setNotes(notes)
        self.noteSync.resetReadState()
        self.setData({
          loading: false,
          failed: false,
          goal: goal,
          items: goal.items || [],
          notes: self.noteSync.getNotes(),
          dueText: goal.dueDate === format.todayKey() ? '今天到期' : format.dueLabel(goal.dueDate) + '到期'
        })
        return self.noteSync.markReadIfNeeded().then(function () {
          self.startNoteSync()
        })
      })
      .catch(function () {
        self.setData({ loading: false, failed: true })
      })
  },
```

`onSendNote` 的成功回调改成：

```javascript
      .then(function (note) {
        self.setData({
          sendingNote: false,
          draftNote: ''
        })
        self.noteSync.mergeOne(note)
      })
```

删除文件末尾的 `formatNote` 函数（同步器已经负责格式化）：

```javascript
function formatNote(note) {
  return Object.assign({}, note, { timeText: format.timeLabel(note.createdAt) })
}
```

- [ ] **Step 8: 运行前端测试，确认全绿**

```powershell
node miniprogram/test/index.js
```

预期：`89/89 通过`。如果 `goal.js` 行数超过 300，先检查是否把轮询逻辑又写回了页面；轮询逻辑必须留在 `note-sync.js`。

- [ ] **Step 9: 提交**

```powershell
git add miniprogram/config.js miniprogram/pages/goal/note-sync.js miniprogram/test/note-sync.test.js miniprogram/test/index.js miniprogram/pages/goal/goal.js
git commit -m "feat(goal): 目标留言轮询与已读回执"
```

---

## Task 4: 留言气泡显示未读/已读

**Files:**
- Modify: `miniprogram/pages/goal/goal.wxml`
- Modify: `miniprogram/pages/goal/goal.wxss`
- Modify: `miniprogram/test/goal.test.js`

**Interfaces:**
- Consumes: `notes[].timeText`（Task 3 生成）
- Consumes: `notes[].readAt`（Task 1 返回）
- Consumes: `notes[].mine`（现有）

- [ ] **Step 1: 先写 WXML 失败测试**

在 `miniprogram/test/goal.test.js` 的末尾、`module.exports = cases` 前面新增：

```javascript
test('目标详情：自己留言的气泡下面有未读/已读', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/goal/goal.wxml'), 'utf8')

  assert.ok(
    wxml.indexOf("item.readAt ? '已读' : '未读'") > 0,
    '自己发的留言必须显示未读/已读状态'
  )
})
```

- [ ] **Step 2: 运行测试，确认先失败**

```powershell
node miniprogram/test/index.js
```

预期：`FAIL 目标详情：自己留言的气泡下面有未读/已读`。

- [ ] **Step 3: 改 WXML**

把 `miniprogram/pages/goal/goal.wxml` 里的留言循环改成：

```xml
      <view wx:for="{{notes}}" wx:key="id" class="note {{item.mine ? 'note-mine' : ''}}">
        <view class="note-bubble">{{item.content}}</view>
        <view class="note-time">
          {{item.timeText}}
          <text wx:if="{{item.mine}}" class="note-read {{item.readAt ? 'is-read' : ''}}">
            · {{item.readAt ? '已读' : '未读'}}
          </text>
        </view>
      </view>
```

- [ ] **Step 4: 改样式**

在 `miniprogram/pages/goal/goal.wxss` 的 `.note-time` 后面新增：

```css
.note-read {
  margin-left: 8rpx;
  color: var(--brand);
}

.note-read.is-read {
  color: var(--ink-3);
}
```

- [ ] **Step 5: 运行前端测试，确认通过**

```powershell
node miniprogram/test/index.js
```

预期：`90/90 通过`。

- [ ] **Step 6: 提交**

```powershell
git add miniprogram/pages/goal/goal.wxml miniprogram/pages/goal/goal.wxss miniprogram/test/goal.test.js
git commit -m "feat(goal): 留言显示未读与已读状态"
```

---

## Task 5: 全量验证

**Files:**
- Verify only；不改代码。

- [ ] **Step 1: 后端全量构建与覆盖率门禁**

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
cd backend
& "$env:TEMP\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd" -q verify
```

预期：退出码 0。若有测试失败或 JaCoCo 覆盖率不达标，先修到绿。

- [ ] **Step 2: 前端全量测试**

```powershell
cd ..
node miniprogram/test/index.js
```

预期：`90/90 通过`。

- [ ] **Step 3: 检查行数红线**

```powershell
(Get-Content miniprogram/pages/goal/goal.js | Measure-Object -Line).Lines
```

预期：≤ 300。若超了，把轮询/合并逻辑留在 `note-sync.js`，不要塞回页面。

- [ ] **Step 4: 开发者工具手工验收**

用两个微信账号（或两台设备）打开同一条目标详情页，确认：

1. 留言时间显示为 `HH:mm:ss`；不是当天的留言显示 `MM-DD HH:mm:ss`。
2. A 在页面里发一条留言，B 的页面最多 3 秒出现，无需退出或下拉刷新。
3. A 的留言气泡下面先显示 `未读`；B 打开详情页后，A 的页面最多约 6 秒变成 `已读`。
4. B 已经停留在详情页时，A 再发一条：B 页面 3 秒内出现，A 这边随后看到 `已读`。
5. B 切到后台再回来，留言继续刷新，没有重复请求或定时器报错。
6. 断网时轮询失败不弹错误 toast，恢复网络后自动继续。

- [ ] **Step 5: 确认工作区**

```powershell
git status --short
```

预期：只包含本次任务的改动；没有编译产物、日志、IDE 配置。

---

## Self-Review

**Spec coverage:**

| 规格要求 | 对应任务 |
|---|---|
| 3 秒轮询、页面隐藏停止 | Task 3（`note-sync.js` + mixin） |
| 失败退避 3/6/12 秒、静默 | Task 3（`pollOnce` + 测试） |
| `GoalNoteView` 透出 `readAt` | Task 1 |
| 对方进页面即已读 | Task 3（`load` 后 `markReadIfNeeded`） |
| 页面内收到新留言也标已读 | Task 3（`merge` 检测 `hasNewOther` + `markReadIfNeeded`） |
| 自己气泡显示未读/已读 | Task 4 |
| 时间显示到秒、跨天带月日 | Task 2 |
| 发送与轮询按 id 去重 | Task 3（`merge` / `mergeOne` + 测试） |
| 轮询失败不影响页面 | Task 3（`pollOnce` catch + 测试） |
| 文档同步 | Task 1 |
| 全量测试 | Task 5 |

**Placeholder scan:** 计划里没有 TBD / TODO / “稍后实现” / “类似 Task N”；每个代码步骤都给了完整代码。

**Type consistency:** `createNoteSync`、`mixin`、`initNoteSync`、`startNoteSync`、`stopNoteSync`、`pollOnce`、`merge`、`mergeOne`、`setNotes`、`getNotes`、`resetReadState`、`markReadIfNeeded` 在任务和代码中保持同名；`GoalNoteView` 使用 5 参数构造；`noteTimeLabel` 在 Task 2 产出、Task 3 消费。
