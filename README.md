# 天气

把今天和明天的天气放在同一屏，出门前看逐小时降水概率，安排出游时看未来 15 天的气温走势。可以固定城市，也可以让天气随位置更新。开启气象预警通知后，还能收到所选地区气象台发布的预警。

**[下载 APK · v1.4.0](https://github.com/DarkDarkdDarkWine/android-weather/releases/download/v1.4.0/weather-1.4.0.apk)** · **Android 9 及以上** · [发行说明](https://github.com/DarkDarkdDarkWine/android-weather/releases/tag/v1.4.0) · [SHA-256](https://github.com/DarkDarkdDarkWine/android-weather/releases/download/v1.4.0/SHA256SUMS.txt)

[选城市](#选城市) · [桌面小组件](#桌面小组件) · [更新与通知](#更新与通知) · [从源码构建](#从源码构建) · [许可](#许可)

<p align="center">
  <img src="docs/screenshots/today.png" width="31%" alt="上海的今日和明日预报、气温曲线与逐小时降水概率">
  <img src="docs/screenshots/themes.png" width="31%" alt="八种天气插画主题的选择界面">
  <img src="docs/screenshots/widget.png" width="31%" alt="4 × 2 桌面小组件的不同布局">
</p>

**安装与更新**　用安卓手机打开下载的 `.apk` 文件。同一签名的旧版可以直接覆盖安装。如果只想查看固定城市，安装后点「添加城市」即可，无需授权定位。

## 选城市

| 使用场景 | 操作方法 | 位置权限 |
| --- | --- | --- |
| 只看一座城市 | 首次打开点「添加城市」，搜索城市、区县或拼音。以后点右上角「＋」继续添加。 | 无需定位 |
| 出差时自动切换 | 点「今日」左上角的纸飞机，开启「跟随当前位置」。移动时只更新一个跟随条目。 | 可用大致位置 |
| 希望桌面小组件也跟着移动 | 开启跟随后，进入「更多 → 后台定位」，按提示设置位置权限。 | 后台跟随需要允许在后台定位 |

点「今日」顶部的城市名，或点底栏「我的」，都能进入「我的城市」。**手动选定城市会停止跟随**。想把当前位置固定下来，可以在「更多」里关闭「跟随当前位置」。

## 看预报

- **今天穿什么**　首页默认同时显示今明两天。点任一天查看日出、日落、紫外线、最大风速和分时天气。如果只想看一天，在「更多」里关闭「今日、明日同屏」。
- **几点带伞**　左右滑动「逐小时预报」查看各时段的降水概率。每日降水概率取当天各时段的最高值。
- **哪天出游**　打开「出游」，从最多 15 天的列表选日期进入详情。也可以左右滑动每日气温曲线，点日期切换。
- **换一种画风**　在「更多 → 更换主题」中选择经典、黑夜、唐风、像素、多彩、折纸、花园或童趣。主题页显示示例天气，选定后首页和小组件一起更新。

## 桌面小组件

打开「更多 → 桌面小组件」，先选尺寸，再点喜欢的版式，最后点「添加到桌面」。如果桌面没有弹出添加界面，长按桌面空白处，在小部件列表中找到「天气」。

| 桌面名称 | 尺寸 | 可选版式 |
| --- | --- | --- |
| 天气 · 实况 | 2 × 2 | 当前天气、未来三天、空气质量、生活指数 |
| 天气 · 预报 | 4 × 2 | 今日与未来、逐日预报、逐时预报、多城天气 |
| 天气 · 全景 | 4 × 4 | 七天气温趋势 |

同一尺寸的组件共用版式。「多城天气」最多显示 4 座已有预报缓存的城市。新加的城市还没显示时，先到「我的」下拉刷新。

## 更新与通知

**气象预警**　在「更多 → 天气通知」打开「气象预警通知」，并允许系统通知。它与早晚预报各有独立开关。当前地点有预警时，「今日」顶部会显示提示，点开可查看气象台原文、发布时间、有效期和防御指南（如有）。也可以从「更多 → 查看气象预警」进入，点右上角刷新。

- **提醒范围**　仅查询当前所选地点，支持中国大陆能匹配到行政区划的城市和区县。匹配本级和上级气象台发布且区域码与所选地点相符的预警。关心某一区县时，请直接选择该区县。只选城市时，不会汇总各区县气象台单独发布的预警。「附近」等无法可靠判断所属区域的地点会提示手动选城。
- **颜色和通知**　红、橙、黄、蓝取自气象台的中文预警标题。新预警和新编号的变更会触发通知，重复刷新同一编号不会反复提醒。点通知可查看该地区的预警列表。切换地区、关闭预警通知或查到预警已解除后，会清除对应通知。
- **时效**　应用在前台查询预警，开启通知后还会随后台任务约每 15 分钟检查。跟随模式需要后台定位权限才能在后台查询。到期或预警列表超过一小时未更新时会隐藏旧预警。网络、系统省电和数据转发可能导致延迟或遗漏，**「暂未查到预警」不代表当地没有预警**。请以当地气象台发布为准，也可查阅[中央气象台预警信号](https://www.nmc.cn/publish/alarm.html)。

**手动刷新**　在页面顶部下拉到「松开刷新」再松手。「今日」和「出游」只刷新当前地点，「我的」刷新所有城市。跟随模式下会先定位，定位失败时保留上次的预报。

**后台更新**　当前城市约每 15 分钟安排一次检查，其他城市约每小时检查一次。有新鲜缓存时会跳过重复请求。系统可能因休眠、省电或网络状况推迟执行。小组件显示的是本地缓存，重绘组件不一定会重新下载预报。

**早晚通知**　在「更多 → 天气通知」打开「早晚天气预报」，并允许系统通知。按所选城市的当地时间，早间（07:00–10:59）报今天，晚间（19:00–21:59）报明天。每个时段最多一次，只有后台任务在该时段成功检查天气才会发送。

### 常见问题

| 现象 | 如何判断 |
| --- | --- |
| 首页已经更新，「上次成功取数」却没变 | 「更多 → 后台更新」只记录当前地点上次在后台成功拉取数据的时间。手动刷新不会改动这条记录。 |
| 打开应用时位置正确，桌面还显示旧地点 | 确认已开启跟随，再检查「更多 → 后台定位」。只允许使用期间定位时，后台会保留跟随地点的上次预报。 |
| 小组件长时间不更新 | 先手动刷新确认网络可用，再到「更多 → 后台更新 → 应用信息」检查系统的省电和自启动设置。 |
| 首页有预警，手机没有提醒 | 确认「气象预警通知」已开启，并检查系统通知权限和「气象预警」通知类别。后台跟随还需允许后台定位。 |
| 位置在区县边界附近，地名有偏差 | 在「更多 → 定位精度」检查精度，或直接手动选城。地名解析失败时，应用可能显示邻近地名或「当前位置」。 |

## 数据来源与隐私

无需账号。城市列表、偏好和预报缓存在本机保存。开启跟随后，坐标四舍五入到小数点后两位，用于解析地名、保存地点及查询预报。后台跟随在更新时定位，任务之间不持续定位。固定城市也需要联网获取新预报。

- 天气预报来自 [Open-Meteo](https://open-meteo.com/en/docs)。空气质量使用 [CAMS 经 Open-Meteo 提供的模型数据](https://open-meteo.com/en/docs/air-quality-api)，按美国 AQI 标度显示，可能与附近站点的实测值不同。
- 气象预警由各地气象台发布，来自[世界气象组织 SWIC 转发的中国气象局 CAP 预警](https://severeweather.wmo.int/sources.html)，覆盖和时效见[使用说明](https://severeweather.wmo.int/note.html)。应用下载预警列表，在本机匹配行政区，再从 SWIC 下载相关原文。预警请求不发送定位坐标，请求的具体预警可能反映所关注的地区。应用在本机保存预警缓存和近期已通知的编号。
- 预报数据采用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，展示时做了数值舍入、时区转换和排版。项目使用个人非商业用途的免费接口，重新发布或商用前请查阅[服务条款](https://open-meteo.com/en/terms)。
- 在线地名来自 [GeoNames](https://www.geonames.org/) 和 Open-Meteo。离线检索未命中时，搜索词可能发往在线地名服务。离线城市数据的来源、处理方式与许可见 [NOTICE-cities.txt](NOTICE-cities.txt)。
- 界面布局参考 MyWeather 的 iPhone 版，插画由本项目用 Android Canvas 绘制。本项目独立运行，与原应用不共享账号、数据或主题库。

## 从源码构建

应用 ID 为 `cn.local.skybook`。项目使用原生 Java 和 [build.sh](build.sh)，无需 Gradle。仓库不包含发布签名私钥。

以下步骤适用于 macOS。准备 JDK 17、Android SDK Platform 35、Build Tools 37.0.0 和系统工具 `openssl`、`zip`、`shasum`。将 `JAVA_HOME` 和 `ANDROID_SDK_ROOT` 分别指向 JDK 与 SDK 的安装目录，确认项目的上级目录可写。

**第一次构建**　在空目录中执行。工具链接和签名文件保存在仓库外的 `.skybook-build` 目录。

```sh
git clone https://github.com/DarkDarkdDarkWine/android-weather.git
cd android-weather
mkdir -p ../.skybook-build/tools/jdk/Contents
mkdir -m 700 -p ../.skybook-build/keys
ln -s "$JAVA_HOME" ../.skybook-build/tools/jdk/Contents/Home
ln -s "$ANDROID_SDK_ROOT/build-tools/37.0.0" ../.skybook-build/tools/android-37.0
ln -s "$ANDROID_SDK_ROOT/platforms/android-35/android.jar" ../.skybook-build/tools/android.jar
bash build.sh --init-key
bash build.sh
```

**后续构建**　在项目根目录执行 `bash build.sh` 即可。安装包位于 `../.skybook-build/天气.apk`。请妥善保管 `../.skybook-build/keys/`，覆盖安装需要原签名。

<details>
<summary>代码入口与测试</summary>

| 功能 | 源码 |
| --- | --- |
| 天气请求与解析 | [Weather.java](src/cn/local/skybook/Weather.java) |
| 选城与定位 | [Cities.java](src/cn/local/skybook/Cities.java)、[LocationFix.java](src/cn/local/skybook/LocationFix.java) |
| 缓存、后台任务与通知 | [Store.java](src/cn/local/skybook/Store.java)、[SkyJob.java](src/cn/local/skybook/SkyJob.java) |
| 预警地区、数据、通知与展示 | [AlertAreas.java](src/cn/local/skybook/AlertAreas.java)、[WarningFeed.java](src/cn/local/skybook/WarningFeed.java)、[Warnings.java](src/cn/local/skybook/Warnings.java)、[WarningPanel.java](src/cn/local/skybook/WarningPanel.java) |
| 插画与桌面小组件 | [Art.java](src/cn/local/skybook/Art.java)、[SkyWidget.java](src/cn/local/skybook/SkyWidget.java) |

运行 `bash tests/follow.sh --compile-only` 可单独检查测试代码的编译。将 Android SDK 的 `platform-tools` 加入 `PATH`，连接测试设备后，运行 `bash tests/follow.sh`。多台设备同时连接时，用 `ANDROID_SERIAL` 指定目标。

默认测试使用内存中的模拟数据，验证跨区移动、手动选城、定位时效、行政区匹配、预警解析、解除、缓存和通知去重。成功时输出四行 `PASS`。另可运行 `bash tests/follow.sh --live`，从设备联网查询上海市级预警，不改变应用设置或发送通知。实际 GPS、通知送达和系统定时需要另行验证。

</details>

## 许可

项目作者拥有版权的代码、文档和素材采用 [MIT + NO CLAUDE 1.0](LICENSE)（`LicenseRef-MITNC-1.0`）。APK 内附完整许可文本，位于 `assets/LICENSE`。

- **使用与分发**　符合许可条件的用户可以使用、修改和分发本项目。分发副本或实质性部分时须保留版权声明、许可声明及第 2 条。衍生作品也须遵守第 2 条。
- **排除范围**　第 2 条不向 Anthropic、其关联方、代表它们行事的人员及为其利益运行的 Claude 等系统授权。独立用户为自己使用项目时仍可自行选择工具，但不能借此授权 Anthropic 留存或训练，详见第 2(c) 条。

由于限制了授权对象，[MITNC-1.0](https://github.com/the-shop/mitnc/blob/main/versions/MITNC-1.0/LICENSE)属于源码可用许可，不符合 [OSI 的开源定义](https://opensource.org/osd)。

[离线城市数据](NOTICE-cities.txt)和[在线预报、空气质量与地名数据](#数据来源与隐私)遵循各自的许可与服务条款。项目许可不授予额外的第三方数据或 API 使用权。

---

同系列 Android 应用 · [壁纸](https://github.com/DarkDarkdDarkWine/android-wallpaper) · [倒数日](https://github.com/DarkDarkdDarkWine/android-countdown)
