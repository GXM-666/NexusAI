# BGE 模型挂载目录

首次部署前将以下模型下载/放置到本目录（或通过环境变量 `NEXUS_MODELS_DIR` 指定目录）：

- `bge-m3/` （对应 `BGE_M3_PATH=/models/bge-m3`）
- `bge-reranker-v2-m3/` （对应 `BGE_RERANKER_LARGE=/models/bge-reranker-v2-m3`）

推荐来源：ModelScope（`BAAI/bge-m3`、`BAAI/bge-reranker-v2-m3`）或 HuggingFace。
compose 以只读方式挂载到 shopkeeper-import / shopkeeper-query 容器的 `/models`。
