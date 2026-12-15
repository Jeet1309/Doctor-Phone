FROM node:24-alpine

WORKDIR /app
ENV NODE_ENV=production
ENV DATA_DIR=/data

COPY package.json ./
COPY src ./src

RUN mkdir -p /data && chown -R node:node /data
VOLUME ["/data"]
EXPOSE 8080

USER node
CMD ["node", "src/server.js"]
