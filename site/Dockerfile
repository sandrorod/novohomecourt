# Página de vendas do Chuá: arquivos estáticos servidos pelo nginx na porta 80.
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY index.html lp1.html lp2.html lp3.html lp4.html /usr/share/nginx/html/
COPY fotos /usr/share/nginx/html/fotos
COPY img /usr/share/nginx/html/img
EXPOSE 80
