# 模型缓存目录（BGE + MinerU，约 7.6G）

`shopkeeper_brain` 运行时通过环境变量读取模型路径，**不需要修改任何业务代码**；
NexusAI 的 compose 已把 `NEXUS_MODELS_DIR`（默认 `./models`）只读挂载到容器
`/modelscope_cache`，并设置以下环境变量：

```env
MODELSCOPE_CACHE=/modelscope_cache
BGE_M3_PATH=/modelscope_cache/models/BAAI/bge-m3
BGE_RERANKER_LARGE=/modelscope_cache/models/BAAI/bge-reranker-v2-m3
MINERU_MODEL_SOURCE=local
```

## 目录约定

把 modelscope 缓存根目录放到 `deploy/models/`（或通过 `.env` 的 `NEXUS_MODELS_DIR` 指向任意目录）：

```text
models/
└── models/
    ├── BAAI/
    │   ├── bge-m3/                         # 约 2.2G
    │   └── bge-reranker-v2-m3/             # 约 2.2G
    └── OpenDataLab--PDF-Extract-Kit-1.0/   # MinerU PDF 解析模型，约 3.2G
```

## 获取方式

### 方式 A：U 盘/内网拷贝（推荐，离线可用）

把已下载好的整个 `modelscope_cache` 目录拷贝到目标电脑的 `deploy/models/` 下
（确保 `deploy/models/models/BAAI/bge-m3` 存在）；或在 `.env` 设置：

```env
NEXUS_MODELS_DIR=D:/ai_models/modelscope_cache
```

模型不会进入 Git 仓库（`.gitignore` 已忽略 `deploy/models/*`）。

### 方式 B：联网自动下载（其他部署者）

```bash
pip install modelscope
export MODELSCOPE_CACHE=./deploy/models
modelscope download --model BAAI/bge-m3
modelscope download --model BAAI/bge-reranker-v2-m3
modelscope download --model OpenDataLab/PDF-Extract-Kit-1.0
```

如网络受限可设置 `MODELSCOPE_DOMAIN`/镜像；下载后目录结构需符合上面的约定。
