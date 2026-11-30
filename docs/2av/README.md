# Maré Alerta — testes da 2ª avaliação

Resultados de 28/11/2026. A suíte original aprovou 159 testes. O teste de controller CT-011 acusou HTTP 201 em duas requisições incompletas, com serviço simulado, quando esperava HTTP 400. O arquivo de reteste registra as duas aprovações com as mesmas entradas após ativar Bean Validation com @Valid. A regressão com os dois casos complementares do checklist aprovou 175 testes.

Os XMLs são extratos dos registros JUnit. Preservam nomes, contagens, datas, resultados e mensagens de asserção. Foram omitidos hostname, propriedades, saídas de processo e pilhas de execução. As pastas baseline e regressao contêm os registros de toda a suíte correspondente.

Use JDK 21 e PostgreSQL 16.15 isolado, com um banco marealerta_test criado localmente. Na raiz, configure DB_USER e DB_PASSWORD com as credenciais locais, defina SPRING_PROFILES_ACTIVE=test e DB_URL=jdbc:postgresql://127.0.0.1:5432/marealerta_test. O Flyway prepara o schema.

    .\gradlew.bat test --tests '*OcorrenciaControllerTest.deveRejeitarOcorrenciaSemCampoObrigatorio' --no-daemon --console=plain
    .\gradlew.bat test --rerun --no-daemon --console=plain

Resultados complementares no [frontend](https://github.com/MonkeyCodeUnama/mare-alerta-frontend/tree/entrega-2av/docs/2av) e na [IA](https://github.com/MonkeyCodeUnama/mare-alerta-ia/tree/entrega-2av/docs/2av).
