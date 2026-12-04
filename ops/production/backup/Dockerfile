FROM postgres:16-alpine
RUN apk add --no-cache aws-cli
COPY backup.sh restore-db.sh schedule.sh /usr/local/bin/
RUN chmod +x /usr/local/bin/backup.sh /usr/local/bin/restore-db.sh /usr/local/bin/schedule.sh
ENTRYPOINT ["/usr/local/bin/schedule.sh"]
