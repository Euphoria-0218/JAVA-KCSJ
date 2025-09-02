# 流感知识与防护自动问答系统（课程设计参考实现）

本项目使用 Java（Spring Boot）+ Lucene + Jsoup 实现的“知识抓取/索引 + 基于检索的问答 + 简单网页客户端（可选浏览器 TTS）”单机应用，适合作为课程设计参考与实践项目起点。

功能特性
- 知识库扩充/更新：从指定权威站点抓取（示例 WHO、CDC、Wikipedia）并抽取正文，建立全文索引。
- 人机问答：基于检索（Lucene + 中文分词 SmartChineseAnalyzer）的问答，返回答案摘要和来源。
- 单机可运行：后端服务、索引存储与静态前端集成于一个 Spring Boot 程序（也可扩展前后端分离与数据库）。

运行
1) 安装 JDK 17+ 与 Maven 3.8+
2) 命令行执行：
   mvn spring-boot:run
3) 浏览器打开：
   http://localhost:8080

主要接口
- GET /api/ask?q=问题
  返回：
  {
    "question": "……",
    "answer": "……",
    "sources": [
      {"title":"...","url":"...","snippet":"...","score": 12.34}
    ]
  }

- POST /api/admin/crawl/default
  触发示例来源（WHO/CDC/Wikipedia 等）的抓取与索引（受网络与站点访问限制）。

- POST /api/admin/crawl/urls
  Body:
  { "urls": ["https://..."] }

- POST /api/admin/doc
  Body:
  { "title": "...", "url": "...", "content": "..." }

快速体验示例
- 触发默认抓取与索引：
  curl -X POST http://localhost:8080/api/admin/crawl/default
- 手动新增文档：
  curl -X POST http://localhost:8080/api/admin/doc -H "Content-Type: application/json" -d '{"title":"示例","url":"https://example.com","content":"这里是正文"}'
- 提问：
  curl "http://localhost:8080/api/ask?q=甲流症状有哪些"

项目结构
- 项目结构见 PROJECT_STRUCTURE.md。
- 参考结构（示例）：
  flu-qa/
  ├─ pom.xml
  ├─ PROJECT_STRUCTURE.md
  ├─ README.md
  ├─ data/
  │  └─ .gitkeep
  └─ src/
     └─ main/
        ├─ java/
        │  └─ com/
        │     └─ example/
        │        └─ fluqa/
        │           ├─ FluQaApplication.java
        │           ├─ controller/
        │           │  ├─ AdminController.java
        │           │  └─ QaController.java
        │           ├─ model/
        │           │  ├─ Answer.java
        │           │  └─ Doc.java
        │           ├─ service/
        │           │  ├─ CrawlService.java
        │           │  ├─ IndexService.java
        │           │  └─ QaService.java
        │           └─ util/
        │              └─ TextUtils.java
        └─ resources/
           ├─ application.properties
           └─ static/
              ├─ index.html
              ├─ app.js
              └─ style.css

配置说明（示例）
- src/main/resources/application.properties 可配置：
  - server.port=8080
  - app.index.dir=./data/index
  - app.crawl.userAgent=Mozilla/5.0 ...
  - app.crawl.timeoutMs=10000
  - app.default.seeds=https://www.who.int/...,https://www.cdc.gov/...,https://zh.wikipedia.org/...
- 首次启动会在 ./data/index 创建 Lucene 索引目录。

实现要点
- 抓取与抽取：基于 Jsoup 获取网页并解析 DOM，提取正文与标题；加入去重、错误重试等健壮性（生产环境建议队列/限速/代理等）。
- 索引：使用 Lucene 建立倒排索引；中文分词使用 SmartChineseAnalyzer（可替换/扩展自定义词库、同义词、高亮等）。
- 检索问答：对用户问题进行检索，综合多条文档片段生成简要回答，并附上来源链接与匹配评分。
- 前端：静态单页（src/main/resources/static），支持浏览器端 Web Speech API 进行 TTS 播报（如浏览器支持）。

开发与扩展建议
- 数据库接入：如需记录用户日志/对话历史，可接入 H2/SQLite/MySQL 等。
- 语义增强：可集成向量检索或大模型 API，进行检索增强生成（RAG）（注意数据合规与成本）。
- 数据来源合规：抓取互联网内容需遵守 robots 协议、版权与使用条款；如条件允许，优先使用官方开放 API 或数据许可来源。

常见问题
- 索引为空/检索无结果：先 POST /api/admin/crawl/default 或 /api/admin/doc，确保 ./data/index 已生成并包含文档。
- 中文分词效果不佳：可引入自定义词典、同义词词库，或切换分词器以提升召回与相关性。
- 站点访问受限：网络环境可能限制访问境外站点；可先用 /api/admin/doc 导入本地整理的权威资料进行验证。

免责声明
- 本示例仅用于教学/课程设计参考，不构成医疗建议。就医问题请遵医嘱。
- 本项目对外抓取的内容仅用于学习与演示，请遵守数据来源的使用条款与版权要求。

许可证
- 如果未声明，默认为仅供学习与演示；请根据课程/项目需要补充 LICENSE。
