# Backup job. Runs one backup and exits, so Railway can start it on a schedule (cron) and it costs nothing in between.
FROM alpine:3.24
RUN apk add --no-cache postgresql17-client openssl aws-cli coreutils \
    && adduser -S -u 10001 backup
COPY backup.sh restore.sh restore-drill.sh /ops/
RUN chmod +x /ops/*.sh
USER backup
ENV BACKUP_DIR=/tmp/backups
CMD ["/ops/backup.sh"]
