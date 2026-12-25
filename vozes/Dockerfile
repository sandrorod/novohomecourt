# Vozes do LABS Mais Basquete. Precisa de processador x86 com AVX2 (os servidores de hoje têm).
FROM node:22-trixie-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates curl && rm -rf /var/lib/apt/lists/*
# O programa oficial, sem Python, conferido pela soma publicada na versão.
RUN set -e; mkdir /tmp/p; curl -fsSL -o /tmp/p/p.tgz https://github.com/kyutai-labs/pocket-tts/releases/download/v4.0.1/pocket-tts-3.3.0-x86_64-unknown-linux-gnu.tar.gz; \
    echo "9abff0aa138a804e44052952d8c3bdaae247fb267ca8f4b83fe178897d1a0559  /tmp/p/p.tgz" | sha256sum -c -; \
    tar -xzf /tmp/p/p.tgz -C /tmp/p; install -m 755 "$(find /tmp/p -type f -name pocket-tts | head -1)" /usr/local/bin/pocket-tts; rm -rf /tmp/p
WORKDIR /app
COPY package.json servidor.js ./
COPY vozes ./vozes
# O modelo é baixado na primeira vez e fica em /modelo: monte um volume aqui para não baixar de novo.
ENV HF_HOME=/modelo PORT=8880 RAYON_NUM_THREADS=2
RUN mkdir -p /modelo && chown node /modelo
USER node
EXPOSE 8880
CMD ["node", "servidor.js"]
