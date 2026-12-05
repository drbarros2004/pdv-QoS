# Entrega 2 — Bernardo / RecebimentoService

Resultado atual de `RecebimentoService`: 43 testes unitários verdes, 34/34 branches (100%), 7 testes de integração verdes, 2 E2E Selenium verdes, 98% de mutation score no PIT e SonarQube de 33 issues para 0. Defeitos #13, #14, #27, #102, #103 e #104 corrigidos.

Testes: [unitários](../src/test/java/net/originmobi/pdv/service/RecebimentoServiceTest.java), [integração](../src/test/java/net/originmobi/pdv/service/RecebimentoServiceIntegrationTest.java), [E2E do cadastro de pessoas](../src/test/java/net/originmobi/pdv/e2e/PessoaCadastroE2EIT.java) e [data de nascimento](../src/test/java/net/originmobi/pdv/service/PessoaServiceTest.java). Issues do SonarQube em [metricas/sonar/RecebimentoService/RecebimentoService-issues.md](../metricas/sonar/RecebimentoService/RecebimentoService-issues.md).

## Técnica funcional

Os casos de teste de `RecebimentoService` foram projetados com classes de equivalência, valores-limite e tabela de decisão. Cada linha aponta o teste que cobre o caso.

### Classes de equivalência — `receber`

| Entrada | Classe válida | Classes inválidas | Testes |
|---|---|---|---|
| `codtitulo` | título existente | `0`, `null`, inexistente | `testReceberTituloZero`, `testReceberTituloNulo`, `testReceberTituloInexistente` |
| `codreceber` | recebimento aberto | inexistente, já processado | `testReceberRecebimentoInexistente`, `testReceberJaProcessado` |
| `vlrecebido` | `0 < v <= saldo das parcelas em centavos` | `<= 0`, `> saldo` | `testReceberValorZero`, `testReceberValorNegativo`, `testReceberAcimaDoTotal`, `testReceberValorMaiorQueSaldoDasParcelas` |
| parcelas do recebimento | lista com parcelas | lista vazia | `testReceberSemParcelas` |
| tipo do título | `DIN` (caixa), `CARTDEB`/`CARTCRED` (cartão) | — | `testReceberDinheiro`, `testReceberCartaoDebito`, `testReceberCartaoCredito` |
| caixa (título `DIN`) | aberto | nenhum aberto | `testReceberDinheiroSemCaixaAberto` |

### Classes de equivalência — `abrirRecebimento` e `remover`

| Entrada | Classe válida | Classes inválidas | Testes |
|---|---|---|---|
| parcela | não quitada, do cliente | quitada, de outro cliente | `testAbrirRecebimentoParcelaQuitada`, `testAbrirRecebimentoSegundaParcelaQuitada`, `testAbrirRecebimentoOutroCliente` |
| `codpes` | cliente existente (mesmo valor, qualquer objeto `Long`) | inexistente | `testAbrirRecebimento`, `testAbrirRecebimentoMesmoClienteIdsDistintos`, `testAbrirRecebimentoClienteInexistente`, `testAbrirRecebimentoClienteNaoEncontradoComParcelaValida` |
| recebimento a remover | aberto | processado | `testRemoverRecebimentoAberto`, `testRemoverRecebimentoProcessado` |

### Valores com fração de centavo

O valor recebido e o saldo de cada parcela são arredondados em centavos antes de validar, quitar e lançar.

| Caso | Esperado | Teste |
|---|---|---|
| recebe 30,004 | abate e lança 30,00 | `testReceberValorRecebidoComFracaoDeCentavo` |
| parcela com saldo 49,996, recebe 50,00 | abatido = lançado = 50,00 | `testReceberTotalAbatidoIgualAoValorLancado`, `saldoComFracaoDeCentavoAbateOMesmoValorLancado` |
| 2 parcelas de 49,996, recebe 100,00 | 50,00 em cada parcela | `testReceberVariasParcelasComFracaoDeCentavo` |
| recebimento antigo com total gravado 99,992, recebe 100,00 | aceita, porque o limite é o saldo das parcelas | `testReceberRecebimentoAbertoComSomaBruta`, `recebimentoAbertoPelaVersaoAnteriorPodeSerQuitado` |
| abertura com 3 parcelas de 33,334 | total 99,99 | `testAbrirRecebimentoSomaParcelasEmCentavos` |

### Valores-limite de `vlrecebido` (parcelas de R$ 50 + R$ 50, saldo R$ 100)

| Valor | Esperado | Teste |
|---|---|---|
| -1,00 | rejeita | `testReceberValorNegativo` |
| 0,00 | rejeita | `testReceberValorZero` |
| 0,01 | aceita, só a 1ª parcela | `testReceberValorMinimo` |
| 30,00 | parcial da 1ª parcela | `testReceberParcial` |
| 50,00 | quita exatamente a 1ª | `testReceberValorIgualPrimeiraParcela` |
| 80,00 | quita a 1ª e abate na 2ª | `testReceberDistribuido` |
| 100,00 | quita as duas | `testReceberTotal` |
| 100,01 | rejeita | `testReceberAcimaDoTotal`, `testReceberTotalComCentavosArredondados` |

### Tabela de decisão de `receber`

| Regra | Título válido | Recebimento aberto | 0 < valor ≤ saldo | Tem parcelas | Tipo | Caixa aberto | Resultado | Teste |
|---|---|---|---|---|---|---|---|---|
| R1 | não | — | — | — | — | — | "Selecione um título..." / "Título não encontrado" | `testReceberTitulo*` |
| R2 | sim | não | — | — | — | — | "Recebimento não encontrado" / "já esta fechado" | `testReceberRecebimentoInexistente`, `testReceberJaProcessado` |
| R3 | sim | sim | > saldo | sim | — | — | "superior aos títulos" | `testReceberAcimaDoTotal`, `testReceberValorMaiorQueSaldoDasParcelas` |
| R4 | sim | sim | sim | não | — | — | "não possue parcelas" | `testReceberSemParcelas` |
| R5 | sim | sim | ≤ 0 | sim | — | — | "Valor de recebimento inválido" | `testReceberValorZero`, `testReceberValorNegativo` |
| R6 | sim | sim | sim | sim | DIN | não | "Nenhum caixa aberto", nada quitado | `testReceberDinheiroSemCaixaAberto` |
| R7 | sim | sim | sim | sim | DIN | sim | quita parcelas + lançamento de caixa | `testReceberDinheiro` |
| R8 | sim | sim | sim | sim | cartão | — | quita parcelas + lançamento de cartão | `testReceberCartaoDebito`, `testReceberCartaoCredito`, `testReceberCartaoNaoConsultaCaixa` |

### Classes de equivalência — data de nascimento no cadastro de pessoas

| Entrada | Classe válida | Classes inválidas | Testes |
|---|---|---|---|
| `data_nascimento` | `dd/mm/aaaa` com data existente | com sufixo (`15/01/2000abc`), data inexistente (`31/02/2000`), nula | `testCadastrarDataDeNascimento*` (`PessoaServiceTest`), `cadastraPessoaPelaInterface` (E2E) |


### Fora das classes: `vlacrescimo` e `vldesconto`

`receber` também recebe acréscimo e desconto, mas eles não entram nas classes de equivalência porque hoje não mudam nenhum resultado observável: só são gravados no recebimento (`setValor_acrescimo` e `setValor_desconto`). A quitação chama `parcelas.receber` com `0.00, 0.00` e o lançamento usa só `vlrecebido`. Também não há validação, então um desconto negativo é aceito. O único teste que passa valores diferentes de zero (`testReceberCartaoNaoConsultaCaixa`, com acréscimo 1,00 e desconto 3,00) confere que eles são gravados no recebimento e não alteram a quitação (`parcelas.receber(11, 40.00, 0.00, 0.00)`) nem o lançamento (40,00). Se a regra de acréscimo e desconto for implementada, eles passam a ter classes próprias (`>= 0` válido, negativo inválido).
