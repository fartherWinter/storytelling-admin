function Start-Infrastructure {
    docker compose -p $env:COMPOSE_PROJECT_NAME -f $script:ComposeFile up -d --wait --wait-timeout 240
    if ($LASTEXITCODE) { throw 'Compose health checks failed' }
    @"
CREATE DATABASE IF NOT EXISTS storytelling_workflow CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL ON storytelling_workflow.* TO 'storytelling'@'%';
"@ | docker compose -f $script:ComposeFile exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root'
    if ($LASTEXITCODE) { throw 'Workflow database initialization failed' }
}
