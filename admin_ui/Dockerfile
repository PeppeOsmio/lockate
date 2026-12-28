FROM --platform=$BUILDPLATFORM node:22-alpine AS builder

WORKDIR /app

COPY package.json yarn.lock .yarnrc.yml ./
RUN corepack enable && yarn install --immutable

COPY . .
RUN yarn build

# only copies: a RUN here would need QEMU in release-backend.yml to build for arm64
FROM nginx:alpine AS app

COPY --from=builder /app/dist /usr/share/nginx/html
COPY public/config.json /etc/nginx/templates/config.json.template
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]
