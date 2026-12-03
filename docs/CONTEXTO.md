# Memória de contexto: EtherRaceSystem

- ID: `ETHERRACESYSTEM`
- Escopo: somente este projeto.
- Índice: [Manual Memory System](https://github.com/mrserluiz/MANUAL-MEMORY-SYSTEM/blob/main/memories/INDEX.md).

## Updates

UPDATE > 02/12/26 - 23:02 - M001A

**Objetivo.** Plugin de raças de fantasia e condições sobrenaturais para o EtherCraft. Raça base e condição adquirida são conceitos distintos.

**Estado verificado no repositório.** A versão documentada é 0.2.1, para Paper 26.3 e Java 25. Lobisomem é uma condição que usa um modelo de lobo e oculta o jogador na forma transformada; vampirismo tem regras de alimentação e exposição ao sol. O Anel Diurno é reconhecido por marca interna: com a integração Accessory ativa, a proteção depende do slot reconhecido; sem ela, o inventário funciona como alternativa. O comando principal é `/raca`.

**Decisão de continuidade.** Preservar `jogadores.yml` na atualização. Evitar depender de um acessório opcional para que a mecânica básica funcione. A documentação descreve limpeza de estado temporário na saída, morte e troca de mundo; isso precisa continuar coberto em alterações futuras.

**Próxima validação.** Testar Anel Diurno com e sem Accessory, formas em Java e Bedrock, e limpeza de estado ao retornar de uma transformação. O JAR implantado e o comportamento no servidor não foram verificados nesta revisão.

**Fontes.** [README](../README.md), [descritor do plugin](../src/main/resources/plugin.yml) e [testes de regras](../src/test/java/br/com/ethercraft/races/RegrasTest.java).

<END UPDATE>
