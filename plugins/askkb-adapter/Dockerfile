FROM python:3.12-slim
ARG PIP_INDEX_URL=https://mirrors.aliyun.com/pypi/simple/
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONPATH=/app/nexus-sdk-python \
    NEXUS_PLUGIN_SCHEMA=/app/docs/schema/nexus-plugin.schema.json
WORKDIR /app
COPY nexus-sdk-python/ /app/nexus-sdk-python/
COPY docs/schema/ /app/docs/schema/
COPY plugins/askkb-adapter/ /app/plugins/askkb-adapter/
RUN pip install --no-cache-dir -i ${PIP_INDEX_URL} --timeout 60 --retries 3 /app/nexus-sdk-python
EXPOSE 8102
CMD ["python", "-m", "uvicorn", "app.main:app", "--app-dir", "/app/plugins/askkb-adapter", "--host", "0.0.0.0", "--port", "8102"]