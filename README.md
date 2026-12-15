# AnkiDroid 2.25.3 · 文件夹式牌组浏览（Deck Folder UI）

> 基于上游 [AnkiDroid 2.25.3](https://github.com/ankidroid/Anki-Android) 的牌组浏览界面改造分支。
> 目标是把"全树形展开 + 显示完整路径名"的牌组列表，改成接近文件管理器的交互：**逐层下钻、局部改名、宫格排列、自然排序、文件夹/牌组固定图标**。
> 只改 UI 与输入交互，**数据库、导出导入、AnkiWeb 同步的牌组名与层级完全不变**。

---

## 1. 它和官方版有什么区别

| 行为 | 官方 2.25.3 | 本分支 |
| --- | --- | --- |
| 列表结构 | 整棵树一次性平铺，靠缩进和三角箭头展开/折叠 | 只显示**当前层级的直接子牌组**，点文件夹进入下一层 |
| 导航 | 无路径概念 | 顶部面包屑 `全部牌组 › 数学 › 数学思想方法`，返回键/返回箭头回上一级 |
| 重命名 | 输入框显示完整路径 `数学::8-方程` | 输入框只显示末段 `8-方程`，提交时自动拼回 `数学::8-方程` |
| 新建牌组 | 永远建在根目录 | 在文件夹内新建，自动继承当前路径（`数学::数学思想方法::第三次作业`） |
| 布局 | 单列列表 | 自适应宫格卡片：每列约 112dp，竖屏 2–3 列，平板/横屏最多 6 列 |
| 排序 | 字典序（`10、11、8、9`） | 自然排序 + 文件夹优先（`8、9、10、11`） |
| 图标 | 统一的展开箭头，无类型区分 | 有子牌组 → **文件夹图标**；叶子牌组 → **文件/牌组图标**，语义固定不随数量变化 |
| 数据 | `父::子` | `父::子`（不变，无新增字段、无自定义 ID） |

---

## 2. 功能细节

### 2.1 文件夹式下钻
- `DeckPickerViewModel` 增加 `flowOfCurrentFolderPath: StateFlow<String?>`（`null` = 根目录），**只存内存，不写库**。
- 列表由 `DeckNode.flattenFolderLevel(folderPath, filter, selectedDeckId)` 生成：取该节点的直接子节点，显示深度统一为 0，天然就是"一层"。
- 搜索（filter 激活）时改为遍历整棵树，搜索结果不会被关在文件夹里；清空搜索回到当前文件夹视图。
- 典型路径：`全部牌组` → `数学`（看到"数学思想方法 / 数学研究"）→ `数学思想方法`（看到 `8-类比法 … 11-图标法`）。

### 2.2 面包屑与返回
- `include_deck_picker.xml` 顶部新增 `deck_breadcrumb_bar`（返回箭头 + 可横向滚动的路径文本），仅在文件夹内可见。
- `DeckPicker` 注册了优先级最高的 `OnBackPressedCallback`：在文件夹内按系统返回键 = 回上一级；到根目录后恢复原有"双击退出 / 同步退出"逻辑。
- 进入/退出文件夹都会 `scrollToPosition(0)`，不会停在上一层的滚动位置。

### 2.3 局部重命名
- `CreateDeckDialog` 新增参数 `renameParentPath`：RENAME 模式下输入框只填末段，`fullyQualifyDeckName()` 负责拼回 `父路径::新名`。
- 父牌组重命名沿用它原有的 `decks.rename(did, fullName)` 后端逻辑，所有 `父::...` 子牌组前缀同步更新（Anki 后端行为，未改动）。
- 重命名完成后 `ViewModel.onDeckRenamed(old, new)` 会跟着修正面包屑路径，不会把你踢回根目录。
- 校验：空名拒绝；新名含 `::` 拒绝并提示；同父级重名沿用原有 `idForName` 冲突检查。

### 2.4 新建自动继承路径
- `showCreateDeckDialog()` 在文件夹内会转成 `SUB_DECK` 对话框，父 ID 由 `decks.idForName(当前路径)` 得到 → 落库名自然是 `当前路径::输入名`。
- 根目录行为与官方一致（建顶层牌组）。

### 2.5 宫格卡片
- 新布局 `res/layout/item_deck_grid.xml`：`MaterialCardView` + 固定图标 + 名称（最多 2 行）+ 新/学/待复习三个数字。
- `DeckAdapter` 重写为卡片适配器（`ItemDeckGridBinding`），保留 `submit / updateSelectedDeck / activityHasBackground` 等原有 API 形状，减少调用方改动。
- `GridLayoutManager` 列数：`min(screenWidthDp / 112, 6)`，下限 2 列。
- 当前选中的牌组用 2dp 主题色描边高亮（原来的整行背景高亮在宫格下不适用）；长按仍弹上下文菜单（重命名/删除/导出/选项等）。

### 2.6 自然排序
- `deckListingComparator`：先文件夹后叶子，再按 `naturalCompare()` 比较名称。
- `naturalCompare()` 把连续数字当作数值比较（`8 < 9 < 10 < 11`），非数字段按字符比较，大小写折叠兜底。
- 只影响**显示顺序**，不写库、不改导出内容。

### 2.7 固定图标
- 文件夹：`res/drawable/ic_deck_folder.xml`（新增矢量图标）；叶子：复用 `ic_baseline_description_24`。
- 判定来自数据本身：`childrenList` 非空 → 文件夹，因此删除最后一个子牌组后父节点会自动变回文件图标。
- 图标跟随主题 tint（深浅色自适应），`contentDescription` 为"文件夹：X / 牌组：X"。

### 2.8 导入后的处理
- `importAdd()` / `importReplace()` 会先 `resetFolder()`，导入完成后回到根目录，避免"停在旧文件夹里以为导入没生效"。

---

## 3. 兼容性声明（重要）

- 数据库仍只保存标准 Anki 牌组名 `父牌组::子牌组`；**没有新增 folderId 字段、没有自定义分隔符、没有单独的"文件夹名"表**。
- `.apkg` / `.colpkg` 导出、导入、AnkiWeb 同步使用的都是同一个完整牌组名，因此在桌面版、官方 AnkiDroid、其它设备上层级与署名完全一致。
- 排序、列数、图标、当前文件夹都是 **UI 状态**，不进 collection，不参与同步。
- 与官方版本混用时不会产生重复牌组或层级错乱。

---

## 4. 构建

### 4.1 本地（只出 arm64-v8a 单包）

```bash
# 需要 JDK 17+、Android SDK platform 36、build-tools 36
./gradlew :AnkiDroid:assembleFullRelease -PabiFilter=arm64-v8a
# 产物：AnkiDroid/build/outputs/apk/full/release/AnkiDroid-full-arm64-v8a-release.apk
```

内存受限机器（<6GB）用这份配置（关 R8，只影响体积不影响功能）：

```bash
MINIFY_ENABLED=false ./gradlew :AnkiDroid:assembleFullRelease -PabiFilter=arm64-v8a --no-daemon \
  "-Dorg.gradle.jvmargs=-Xmx1400m -XX:MaxMetaspaceSize=512m" \
  "-Dkotlin.daemon.jvmargs=-Xmx1400m -XX:MaxMetaspaceSize=512m"
```

### 4.2 GitHub Actions

仓库内 `.github/workflows/build-arm64.yml`：手动 `workflow_dispatch` 或 push 到 `main` 触发，安装 SDK 36、执行 `assembleFullRelease -PabiFilter=arm64-v8a`、上传 `AnkiDroid-arm64-v8a-apk` 产物。workflow 内设 `MINIFY_ENABLED: false`（跳过 R8），托管 runner 上更快更稳。

---

## 5. 安装

- 包名 `com.ichi2.anki`，版本 2.25.3，targetSdk 36，原生库只有 `lib/arm64-v8a`（32 位 / x86 设备装不上）。
- 使用上游 `tools/fallback-release-keystore.jks` 签名，**与官方发行版签名不同**：手机里若已装官方版或 Play 版，必须先卸载或先做备份，否则报签名冲突。
- 建议流程：官方版内完整备份（文件或 AnkiWeb）→ 卸载 → 安装本 APK → 恢复备份，牌组层级不受影响。

---

## 6. 验收清单

1. 进入 `数学` 只看到直接子牌组；进入 `数学::数学思想方法` 只看到 `8-类比法 … 11-图标法`。
2. 面包屑显示 `全部牌组 › 数学 › 数学思想方法`；返回键回上一级；根目录下返回键仍是退出逻辑。
3. 重命名 `数学::数学思想方法::第一次作业` → 输入框只显示 `第一次作业`；改名后库中为 `数学::数学思想方法::新名`。
4. 在 `数学::数学思想方法` 内新建 `第三次作业` → 落库 `数学::数学思想方法::第三次作业`。
5. 排序 `8 / 9 / 10 / 11` 正确；竖屏 2–3 列、横屏/平板 4–6 列，名称不截断溢出。
6. 有子牌组显示文件夹图标，叶子显示文件图标；删掉最后一个子牌组后父节点回退为文件图标。
7. 导出 `.apkg` → 桌面版/官方版导入，层级与牌组名不变；搜索时能跨文件夹命中。
8. 深色/浅色模式下图标 tint 正常，TalkBack 读作"文件夹：X / 牌组：X"。

---

## 7. 已知限制

- 宫格模式下不再提供"树形展开/折叠"（折叠状态仍保存在 collection 里，但本 UI 不展示）。
- 搜索时结果按整树平铺展示（宫格排队），不带层级缩进；这是刻意取舍，保证搜索能命中任意深度。
- 本分支只做 UI 层改造，未改动 libanki / 后端，因此不存在新旧后端行为差异。
- release 无 R8 时 APK 约 54MB（有 R8 约 20MB），功能一致。

---

## 8. 本次改动的文件

```
AnkiDroid/src/main/java/com/ichi2/anki/DeckPicker.kt                      宫格、面包屑、返回键、重命名/新建入口
AnkiDroid/src/main/java/com/ichi2/anki/deckpicker/DeckPickerViewModel.kt  当前文件夹状态、层级列表、重命名后路径修正
AnkiDroid/src/main/java/com/ichi2/anki/deckpicker/DisplayDeckNode.kt      子节点展开、isFolder、自然排序比较器
AnkiDroid/src/main/java/com/ichi2/anki/widgets/DeckAdapter.kt             宫格卡片适配器、固定图标、点击分流
AnkiDroid/src/main/java/com/ichi2/anki/dialogs/CreateDeckDialog.kt        局部重命名、:: 校验、完整路径拼回
AnkiDroid/src/main/res/layout/item_deck_grid.xml        （新增）宫格卡片
AnkiDroid/src/main/res/layout/item_deck.xml             （删除）旧树形行布局
AnkiDroid/src/main/res/layout/include_deck_picker.xml     面包屑栏
AnkiDroid/src/main/res/drawable/ic_deck_folder.xml      （新增）文件夹图标
AnkiDroid/src/main/res/values/30-deck-folder.xml、values-zh-rCN/…         新增文案
gradle.properties / lint.gradle      仅为受限内存环境构建参数，与功能无关
.github/workflows/build-arm64.yml    （新增）arm64 单包构建
```

---

## 9. 分支与发布

- `main`：改造后的完整源码 + CI workflow。
- `feature/deck-folder-ui`：与 `main` 同提交的功能分支，便于对比与回滚。
- Release 附件：`AnkiDroid-arm64-v8a-release.apk`（无 R8，约 54MB）。

上游项目与本分支均遵循 **GPL-3.0-or-later**（见 `COPYING`）。
