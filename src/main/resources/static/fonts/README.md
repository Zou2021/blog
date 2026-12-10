# Blog font sources

The public blog self-hosts the following font assets:

- **LXGW WenKai Screen**: `lxgw-wenkai-screen-webfont` 1.7.0 —— 只保留按本站实际用字生成的
  `files/lxgwwenkaiscreen-site.woff2`（线上走七牛 CDN 那份，这里是回源备用）。
  Typeface license: SIL Open Font License 1.1. Webfont packaging license: MIT.
  Source: <https://github.com/chawyehsu/lxgw-wenkai-webfont>
  生成子集的原料是上游那 97 个按 Unicode 范围切的分片（约 5 MB）。2026-09-23 起不再随代码打包，
  需要重新生成时从 npm 取：`npm pack lxgw-wenkai-screen-webfont@1.7.0`，解开后在 `files/` 下。
- **Inter**: 4.1, `InterVariable-latin.woff2` —— 官方 `InterVariable.woff2` 的拉丁子集。
  License: SIL Open Font License 1.1.
  Source: <https://github.com/rsms/inter>
- **JetBrains Mono**: 2.304, `*-latin.woff2` —— 官方 regular/bold 的拉丁子集。
  License: SIL Open Font License 1.1.
  Source: <https://github.com/JetBrains/JetBrainsMono>

## 关于 `-latin` 子集

Inter 与 JetBrains Mono 都只保留了拉丁、拉丁扩展 A、通用标点和少量常用符号
（见 `css/blog-fonts.css` 里的 `unicode-range`）：

| 字体 | 原始 | 子集 |
|---|---|---|
| InterVariable | 352,240 | 77,720 (22.1%) |
| JetBrainsMono-Regular | 92,164 | 20,484 (22.2%) |
| JetBrainsMono-Bold | 94,588 | 21,288 (22.5%) |
| 合计 | 538,992 | 119,492 (省 419,500) |

完整 Inter 覆盖 2852 个码点，含西里尔 249、希腊 105、各类符号 1850 个；
站点是中文为主 + 少量拉丁，这些基本用不到。缺字形时浏览器会顺着字体栈回落到
PingFang SC / 系统字体，不会出现豆腐块，所以裁掉是安全的。

Inter 的两个可变轴（`opsz`、`wght`）都保留了。把 `opsz` 固定成 14 还能再省 27 KB，
但那会改变光学尺寸的渲染行为，没做。

重新生成用 fonttools 的 `Subsetter`，码点范围见 `blog-fonts.css` 的 `unicode-range`；
`FontSubsetContractTest` 会在文件被换回完整版或体积异常时失败。

Keep the license files in each font directory when updating or redistributing
the assets.

## 本地中英文标题字重（2026-10-29）

`noto-serif-sc/` 与 `noto-sans-sc/` 提供 Noto Serif SC / Noto Sans SC 的真实可变字重。衬线与无衬线主题继续保留各自风格，同一个标题的中文、英文、数字不再各自回退到不同系统字体。标题统一为 700，正文及有意强调保留层级。

来源为 Google Fonts 官方仓库的 `ofl/notoserifsc`、`ofl/notosanssc`，许可证分别保留在字体目录的 `OFL.txt`。完整 TTF 不入库；来源 URL、SHA-256、字重轴、各分片字形范围与输出校验值在 `cjk-manifest.json` 中。

使用 `fonttools[woff]==4.68.0`，运行 `tools/fonts/build-blog-cjk.py --source-dir <原始TTF目录> --critical-html <公开首页HTML快照>`。输入文件名为 `NotoSerifSC.ttf`、`NotoSansSC.ttf`。工具按 GB2312、站点源文件及现有公开夹具用字生成分片，将首页用字优先聚合；浏览器仅加载页面需要的 Unicode 分片，不直接下载整套完整字库。可变字重轴保留，避免把只有常规字重的字体强行当成粗体。

生成的 `site-cjk-fonts.css` 由共享基础样式引入，字体 URL 带内容 SHA-256 版本参数，避免 `/fonts` 一年 immutable 缓存留下旧文件。更新字体时须同时提交生成 CSS、字体分片、清单与引入版本。`BlogCjkFontContractTest` 校验文件、范围、字重及缓存版本；浏览器检查实际使用的字体，并比较中英文 400/700 的真实绘制结果。
