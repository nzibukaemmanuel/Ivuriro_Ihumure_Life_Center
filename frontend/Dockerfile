FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build --configuration production

FROM nginxinc/nginx-unprivileged:1.27-alpine
USER root
RUN mkdir -p /etc/nginx/snippets && rm -f /etc/nginx/conf.d/default.conf
COPY docker/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY docker/default.conf.template /etc/nginx/templates/default.conf.template
COPY docker/15-resolver.sh /docker-entrypoint.d/15-resolver.sh
RUN chmod +x /docker-entrypoint.d/15-resolver.sh && chown -R 101:0 /etc/nginx/conf.d /etc/nginx/snippets
COPY --from=build /src/dist/frontend/browser /usr/share/nginx/html
USER 101
ENV PORT=8080
EXPOSE 8080
