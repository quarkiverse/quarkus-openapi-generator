# Moqu: reposicionamento como mock server automático

Data: 2026-12-11
Status: rascunho para aprovação

## Intenção e porquê

Hoje a Moqu lê specs OpenAPI em dev mode e oferece, na Dev UI, um `wiremock-mappings.json` para baixar. O mock em si não responde a nada: a pessoa precisa subir um WireMock por conta própria. A única reclamação recebida foi justamente essa ("não gera stubs automaticamente", ver #1145). Ninguém usa a extensão hoje, o que dá liberdade para mudar o que ela entrega.

O objetivo é reposicionar a Moqu como **o mock do seu OpenAPI dentro do próprio Quarkus: sem container, sem configuração, já ligado ao client gerado**. O reposicionamento também serve de base para um post no blog do Quarkus (projeto separado, ver "Fora deste documento").

### Diferencial frente ao `quarkus-microcks`

O Microcks sobe um container via Dev Services e exige montar a URL de cada client à mão. A Moqu ganha em quatro pontos:

1. **Sem configuração com o client gerado.** O mesmo spec gera o client (`quarkus-openapi-generator`) e o mock, e a Moqu aponta a URL do client para o mock automaticamente, em dev e em teste. Este é o diferencial central.
2. **Sem container.** O mock roda na mesma JVM. Inicia rápido, recarrega com o spec e funciona em CI sem Docker.
3. **Porta de saída.** Os stubs são mappings WireMock de verdade, os mesmos que estão rodando, e podem ser exportados.
4. **Dev UI rica.** A Dev UI é o console da Moqu.

O Microcks continua sendo a resposta para quem precisa de testes de contrato, AsyncAPI, gRPC ou GraphQL.

## Objetivos

- Com a dependência adicionada e um spec na pasta, `quarkus dev` já serve os endpoints mockados, sem nenhum passo manual.
- O mesmo mock responde durante `@QuarkusTest`.
- O RestClient gerado a partir de um spec chama o mock desse spec em dev e em teste sem configuração quando a pessoa não definiu uma URL própria, e com uma linha `%dev.`/`%test.` (sugerida pela Moqu no log) quando definiu.
- Dev UI com abas: Endpoints, Contrato, Log de chamadas e, numa segunda fase, Rest clients.
- Um spec quebrado não derruba a aplicação: o erro aparece (log e Dev UI) e o mock segue com a última versão válida.

## Não objetivos

- Testes de contrato, AsyncAPI, gRPC, GraphQL ou console fora da Dev UI (território do Microcks).
- Falhas de rede e latência (timeouts, indisponibilidade, conexão derrubada). Isso é papel do [Quarkus Resiliency Testing](https://quarkus.io/blog/quarkus-resiliency-testing/), que atua sobre o mesmo RestClient gerado. O post vai mostrar os dois juntos.
- Situações temporárias em runtime (forçar status, latência, trocar o exemplo que responde), seja pela Dev UI ou por uma API de teste. No teste, uma resposta de negócio vem do contrato. Se ela não existe no spec, a pessoa adiciona o exemplo.
- Rodar em produção ou em imagem nativa. A Moqu só atua em dev e em teste.
- `@QuarkusIntegrationTest` (pode vir depois).

## Anti-objetivos (o que tornaria isso um fracasso mesmo funcionando)

- Exigir Docker ou um container.
- Exigir que a pessoa configure a URL do client à mão quando ela não definiu nenhuma URL. Também é fracasso redirecionar para o mock, sem ela pedir, uma URL que ela definiu.
- Divergência entre o que a Dev UI mostra ou exporta e o que o mock realmente responde.
- Reescrever o spec da pessoa perdendo comentários ou formatação.
- A Moqu ativa em produção, ou vazando dependências para o runtime de produção.

## Abordagens consideradas

| Abordagem | Resumo | Decisão |
|---|---|---|
| A. Rotas próprias no servidor HTTP do Quarkus | Registrar os endpoints mockados no Vert.x da aplicação, com o casamento request/exemplo escrito por nós. | Descartada. Sem dependência nova, mas casamento por query, header e body, journal de requisições e "requisição mais próxima" seriam código nosso, e o JSON exportado viraria uma tradução, não o que está rodando. |
| **B. WireMock embutido na JVM** | A Moqu sobe um WireMock (`wiremock-standalone`, sombreado) dentro do processo, numa porta própria, em dev e em teste, e carrega os mappings gerados. | **Escolhida.** O casamento, o journal (log) e os near-misses (diagnóstico de 404) já vêm prontos, e o export é exatamente o que roda. Riscos: peso da dependência e comportamento no hot reload do dev mode e no `@QuarkusTest`. |
| C. WireMock em container (Dev Services / `quarkus-wiremock`, #1008) | Usar um WireMock containerizado. | Descartada. Exige Docker e quebra o pilar "sem container". |

## O que foi decidido

### Fontes de specs

- **Por padrão, a Moqu mocka os specs do client**: os mesmos arquivos que o `quarkus-openapi-generator` client usa para gerar código (padrão `src/main/openapi`, respeitando `quarkus.openapi-generator.client.input-base-dir` e os filtros globais `include`/`exclude`). Em teste, os specs de `src/test/openapi` também entram. *Decisão minha:* specs vindos de coordenadas Maven (GAV) e de `OpenApiSpecInputProvider` customizados ficam fora desta entrega, porque exigiriam que a Moqu dependesse do módulo client.
- A pasta atual (`quarkus.openapi-generator.moqu.resource-dir`, padrão `openapi` em `src/main/resources`) continua funcionando para quem quer mockar sem usar o client gerado.
- Specs com o mesmo nome em subpastas diferentes não podem se sobrescrever, como acontece hoje.

### Servidor de mock

- Um WireMock embutido, iniciado pela extensão em dev e em teste, numa porta própria (configurável, com padrão que não colida entre dev e teste, nos moldes de `quarkus.http.port` e `quarkus.http.test-port`).
- Cada spec é servido sob um prefixo próprio no mesmo servidor (por exemplo `http://localhost:<porta>/<spec>/users/1`), para que dois specs com o mesmo path não colidam.
- Ao mudar um spec em dev mode, os mappings são recarregados sem reiniciar o WireMock, sempre que possível.
- *Decisão minha:* para specs do client, o codegen do client roda antes e falha primeiro com um spec inválido, então a promessa abaixo cobre só os specs da pasta própria da Moqu. Mudar o codegen do client está fora do escopo.
- Se um spec falhar no parse ou no mapeamento, a aplicação sobe mesmo assim. O erro vai para o log com uma mensagem curta (nunca o spec inteiro, como acontece hoje) e para a Dev UI, e o mock daquele spec segue com a última versão válida (ou fica vazio, se nunca houve uma).

### Ligação automática com o client gerado

- Para cada spec do client, a Moqu define `quarkus.rest-client.<config-key>.url` apontando para o prefixo daquele spec no WireMock, em dev e em teste.
- A config key é calculada da mesma forma que o client: `quarkus.openapi-generator.client.spec.<spec>.config-key` quando configurada, senão o nome do arquivo sanitizado (`OpenApiClientGeneratorWrapper.transformToSafeConfigKey`, por exemplo `users-api.yaml` vira `users-api_yaml`).
- **Qualquer URL configurada pela pessoa vence** (decisão do Matheus): com ou sem perfil (`quarkus.rest-client.<key>.url` puro também conta). A Moqu só preenche a URL quando ninguém configurou, por exemplo quando o client depende do `baseUri` vindo de `servers` no spec. Nada que hoje funciona muda de destino sem a pessoa pedir.
- *Decisão minha:* para quem já tem URL configurada, a Moqu expõe a URL do mock de cada spec como propriedade (nome a definir pelo builder) e, na inicialização, loga uma dica por client não redirecionado, mostrando a linha `%dev.`/`%test.` que aponta para o mock. Assim, aderir continua sendo uma linha.
- **Um spec que não gera nenhum stub não é ligado ao client** (decisão do Matheus). O client mantém a URL dele, e a Moqu avisa no log e na Dev UI ("users-api.yaml: nenhum exemplo, client não redirecionado"). Um spec com pelo menos um stub é ligado normalmente. Os 404 das operações sem exemplo aparecem no diagnóstico da aba Log. A decisão é refeita no hot reload, quando exemplos são adicionados ou removidos.
- Deve haver um jeito de desligar a ligação automática, globalmente e por spec.

### Dev UI (layout em abas, escolhido sobre o workspace lado a lado)

```
Moqu · users-api.yaml ▾
[ Endpoints ] [ Contrato ] [ Log de chamadas ] [ Rest clients* ]
```

- **Seletor de spec** no topo.
- **Endpoints:** operações e os exemplos de cada uma (`john (1) → 200`). Escolher um, enviar e ver a resposta (status, tempo, headers, body). Copiar como `curl`, ver o mapping WireMock e baixar o JSON de mappings como ações secundárias. Avisos para operações que não geraram stub, com o motivo (por exemplo, "PUT /users/{id} sem exemplos").
- **Contrato:** editor do arquivo do spec. Salvar grava o arquivo como foi editado (texto bruto, preservando comentários e formatação), e o mock recarrega. *Decisão minha:* antes de gravar, a aba valida o spec e mostra os erros. Se houver erro, pede confirmação para salvar mesmo assim, já que um spec do client inválido derruba o dev mode pelo codegen do client. Editar um spec do client também regenera o client no hot reload. Isso é esperado, mas a aba deve deixar claro quando o arquivo é usado pelo client.
- **Log de chamadas:** requisições recebidas pelo WireMock com método, path, status, qual exemplo respondeu e, quando der para identificar, qual client chamou. Nos 404, a requisição mais próxima que não casou e por quê (near-miss do WireMock).
- **Rest clients (segunda fase):** lista os clients gerados e seus métodos. A pessoa preenche os parâmetros e a chamada é feita pelo client real (URL, headers e autenticação configurados). Fica fora da primeira entrega.

### Testes

- Em `@QuarkusTest`, o WireMock sobe com os mesmos mappings e os clients apontam para ele. Nada a configurar no caso padrão.
- Não há API de teste da Moqu. Respostas de negócio vêm do contrato, e falhas de rede vêm do Resiliency Testing.

### Correções que bloqueiam o reposicionamento

Fazem parte desta entrega porque, com o mock servindo de verdade, elas quebram a experiência principal:

- Resposta sem `content` (por exemplo `204`) causa NPE: deve gerar um stub sem body.
- Resposta `default` causa "Invalid status code": deve ser tratada (ignorada com aviso, ou mapeada para um status definido pelo builder).
- Exemplo com valor objeto ou array (YAML ou JSON estruturado) causa "Object is not a String": deve ser serializado como JSON.
- `Content-Type` ausente na resposta gerada (`headers: {}`): a resposta deve levar o media type do exemplo.
- Um spec com erro derruba o build com o conteúdo inteiro na mensagem: ver "Servidor de mock" acima.

## Restrições

- Quarkus 4.0.1 e Java 21 (versões atuais do projeto).
- Nada de container nem de Docker.
- As dependências do WireMock não podem vazar para o runtime de produção nem conflitar com o Jackson e o Vert.x da aplicação (motivo para usar o artefato sombreado).
- Namespace de configuração em kebab-case sob `quarkus.openapi-generator.moqu.*`, seguindo o layout definido em #1839.
- A extensão continua com status `preview`. Não há usuários, então não é preciso manter compatibilidade com o endpoint atual `/q/moqu/.../wiremock-mappings.json`.

## Deixado para o builder

- Validar logo no início, com um protótipo descartável, que o WireMock embutido funciona no hot reload do dev mode e no `@QuarkusTest` (classloading, ciclo de vida, portas). Se não funcionar, voltar a esta decisão antes de seguir.
- Mecanismo exato para definir `quarkus.rest-client.<key>.url` (config source, `RunTimeConfigurationDefaultBuildItem` ou outro) respeitando valores explícitos.
- Como a Moqu descobre os specs e as config keys do client: ler a mesma configuração ou receber um build item do módulo client. Preferir o que não cria dependência obrigatória da Moqu no client.
- Nomes e valores padrão das novas propriedades de configuração.
- Como identificar "qual client chamou" no log (por exemplo, um header adicionado por um filtro do client em dev e teste). Se for caro, o campo pode ficar de fora.
- Como a aba Contrato grava o arquivo: ela edita o arquivo-fonte em `src/`, não a cópia em `target/`.
- Testes e atualização da página `moqu.adoc` (os exemplos de lá usam JSON dentro de string por causa do bug de exemplos objeto).

## Fora deste documento

- **Correções restantes** (projeto 2): `example` no singular, query params, headers e request body no casamento, `$ref` para `components/examples`, schemas do tipo array virando `""` e os erros de digitação da doc.
- **Post no blog** (projeto 3): depende desta entrega. Título provisório: "Do OpenAPI ao mock em zero passos com Quarkus". Deve mostrar a Moqu com o client gerado e o Resiliency Testing.
