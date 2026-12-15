# AnkiDroid 牌组浏览 UI 改造（源码交付说明）

本包是在 AnkiDroid 2.25.3 源码基础上完成“文件夹式牌组浏览”改造的完整可构建工程。

## 一、改了什么

### 1. 文件夹式下钻
- `DeckPickerViewModel` 新增 `flowOfCurrentFolderPath`（仅 UI 状态，不入库），列表只显示当前层级的直接子牌组。
- `DisplayDeckNode.kt` 新增 `flattenFolderLevel()`：根目录显示顶层牌组，进入 `数学` 只显示 `数学::数学思想方法` 等直接子牌组。
- 子文件夹内按系统返回键 / 顶部返回箭头回到上一级；`include_deck_picker.xml` 新增面包屑栏（`全部牌组 › 数学 › 数学思想方法`）。
- 搜索（filter）仍遍历整棵树，避免搜索结果被藏在文件夹里。

### 2. 局部重命名
- `CreateDeckDialog` 新增 `renameParentPath`：输入框只显示最后一段（`数学::8-方程` 显示 `8-方程`），提交时拼回 `父路径::新名`。
- 父牌组重命名后，若当前正在浏览该父路径或其子路径，面包屑路径同步跟随（`ViewModel.onDeckRenamed`）。
- 校验：空名拒绝；名称含 `::` 拒绝并提示；同父路径重名仍由原有 `idForName` 检查拦截。

### 3. 新建子牌组继承当前路径
- 在文件夹内点“新建牌组”，改为对该文件夹发起 `SUB_DECK` 创建，落库名为 `当前路径::输入名`。
- 根目录行为不变。

### 4. 网格 / 宫格排列
- 新增 `res/layout/item_deck_grid.xml` 卡片布局（固定图标 + 名称 + 新/学/待复习数字）。
- `DeckAdapter` 重写为卡片适配器；`GridLayoutManager` 列数按屏幕宽度自适应（每列约 112dp，2–6 列）。
- 当前牌组用卡片描边高亮，长按仍出上下文菜单。

### 5. 自然数字排序
- `deckListingComparator`：文件夹优先，其次按 `naturalCompare()` 分段比较（数字按数值），`8-方程 / 9-数列 / 10-化归法2 / 11-图标法` 顺序正确。
- 只影响显示顺序，不改库中牌组名。

### 6. 固定文件夹/牌组图标
- 有子牌组的节点：`ic_deck_folder`（新增矢量图），点击进入下一层。
- 叶子牌组：`ic_baseline_description_24`，点击进入学习。
- 图标随主题 tint、深浅色自动适配，`contentDescription` 为“文件夹：X / 牌组：X”。

### 7. 兼容性
- 数据库仍存 Anki 标准 `父::子` 完整牌组名；未新增字段、未改分隔符。
- 导出 `.apkg/.colpkg`、导入、AnkiWeb 同步的牌组署名与层级完全不变。
- 导入时自动退出文件夹回到根目录，避免“导入没生效”的错觉。

## 二、改动的文件清单

```
AnkiDroid/src/main/java/com/ichi2/anki/DeckPicker.kt
AnkiDroid/src/main/java/com/ichi2/anki/deckpicker/DeckPickerViewModel.kt
AnkiDroid/src/main/java/com/ichi2/anki/deckpicker/DisplayDeckNode.kt
AnkiDroid/src/main/java/com/ichi2/anki/widgets/DeckAdapter.kt
AnkiDroid/src/main/java/com/ichi2/anki/dialogs/CreateDeckDialog.kt
AnkiDroid/src/main/res/layout/include_deck_picker.xml      (新增面包屑栏)
AnkiDroid/src/main/res/layout/item_deck_grid.xml            (新增，卡片布局)
AnkiDroid/src/main/res/layout/item_deck.xml                 (删除，旧的树形行布局)
AnkiDroid/src/main/res/drawable/ic_deck_folder.xml          (新增，文件夹图标)
AnkiDroid/src/main/res/values/30-deck-folder.xml            (新增文案)
AnkiDroid/src/main/res/values-zh-rCN/30-deck-folder.xml     (新增中文文案)
gradle.properties                                            (构建内存参数，见下)
lint.gradle                                                  (本地构建临时关闭 release lint)
```

> `gradle.properties` / `lint.gradle` 只是本机 4GB 内存环境的构建参数调整，与功能无关，
> 正式构建时可还原为上游默认值。

## 三、构建

```bash
# 环境：JDK 17+、Android SDK platform 36 / build-tools 36
# 只出 arm64-v8a 一个 APK
./gradlew :AnkiDroid:assembleFullRelease -PabiFilter=arm64-v8a
# 产物：AnkiDroid/build/outputs/apk/full/release/AnkiDroid-full-arm64-v8a-release.apk
```

内存受限机器（<6GB）建议加：

```bash
MINIFY_ENABLED=false ./gradlew :AnkiDroid:assembleFullRelease -PabiFilter=arm64-v8a --no-daemon \
  "-Dorg.gradle.jvmargs=-Xmx1400m -XX:MaxMetaspaceSize=512m" \
  "-Dkotlin.daemon.jvmargs=-Xmx1400m -XX:MaxMetaspaceSize=512m"
```

`MINIFY_ENABLED=false` 只是关掉 R8 压缩（APK 体积变大），不影响功能；内存充足时不加即可。

## 四、验证建议

1. 重命名 `数学::数学思想方法::第一次作业` → 输入框只显示 `第一次作业`，改名后库中为 `数学::数学思想方法::改名`。
2. 在 `数学::数学思想方法` 内新建 `第三次作业`，落库名为 `数学::数学思想方法::第三次作业`。
3. 导出 `.apkg` 后导入桌面版 / 其它设备，层级与牌组名不变。
4. 排序检查 `8 / 9 / 10 / 11`；网格在竖屏、横屏、平板下分别为 2–6 列。
5. 有子牌组的牌组显示文件夹图标，叶子牌组显示文件图标；删除最后一个子牌组后父节点图标回退为文件图标。
