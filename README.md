# 家具管理系统（HTML + Java，无数据库）

一个小体量的家具管理系统示例：

- 前端：`HTML + CSS + JavaScript`
- 后端：`Java HttpServer`
- 数据：存放在后端内存中（重启服务后恢复为初始示例数据）

## 功能

- 查看家具列表
- 新增家具
- 编辑家具
- 删除家具

## 目录结构

- `src/Main.java`：后端服务与 API
- `web/index.html`：页面
- `web/style.css`：样式
- `web/app.js`：前端逻辑

## 运行方式

在项目根目录执行：

```bash
javac -d out src/Main.java
java -cp out Main
```

启动后访问：

[http://localhost:8080](http://localhost:8080)
