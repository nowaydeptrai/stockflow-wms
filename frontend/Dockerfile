FROM alpine:3.24@sha256:f59abe656b692d901e184be3445e084786602108599d2a51d229c0f5a48c71bf AS build
# install-node.sh pins Alpine's signed Node 24.24.0-r0 without npm/Yarn/Corepack.
COPY docker/install-node.sh /opt/install-node.sh
RUN apk upgrade --no-cache && sh /opt/install-node.sh
COPY docker/install-pnpm.cjs docker/pnpm-toolchain.json /opt/pnpm-bootstrap/
RUN node /opt/pnpm-bootstrap/install-pnpm.cjs /opt/pnpm
ENV PATH="/opt/pnpm:${PATH}"
WORKDIR /app
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
RUN --mount=type=cache,id=stockflow-pnpm12-node24,target=/root/.local/share/pnpm/store,sharing=locked \
    pnpm install --frozen-lockfile
COPY index.html vite.config.ts vitest.config.ts playwright.config.ts tsconfig*.json ./
COPY src ./src
COPY public ./public
RUN pnpm run build


FROM nginx:1.30.9-alpine@sha256:d73f82764762e5dcbc78a3c33a6d5834d00552cc2f32455e9da7cc7763e2d1c5
RUN apk upgrade --no-cache
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
