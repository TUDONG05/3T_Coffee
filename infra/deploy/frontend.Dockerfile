FROM nginx:1.28-alpine
COPY infra/deploy/web.conf /etc/nginx/conf.d/default.conf
COPY web/ /usr/share/nginx/html/
RUN chmod -R a+rX /usr/share/nginx/html
