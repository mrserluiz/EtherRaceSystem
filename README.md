# EtherRaceSystem 0.2.1 — Paper 26.3

Raças de fantasia e condições sobrenaturais para o EtherCraft. Requer **Paper 26.3 e Java 25**. Sem dependência obrigatória de GSit, ProtocolLib ou plugins de disfarce.

## Instalação e atualização

1. Desligue o servidor e faça backup do JAR anterior e de `plugins/EtherRaceSystem/`.
2. **Extraia o ZIP do Actions**. Instale somente `EtherRaceSystem-0.2.1.jar` em `plugins/`, substituindo o JAR anterior. Não deixe as duas versões instaladas.
3. Reinicie completamente. Preserve `jogadores.yml`: raças, condições e UUIDs da V0.1.1 continuam válidos.
4. Confira `/version EtherRaceSystem` e `/raca`. Quem não escolheu raça recebe a seleção após entrar.

As opções novas são acrescentadas ao `config.yml` existente, preservando os valores antigos. Bruxas e magos são papéis autorizados pela permissão `etherracesystem.magia`, não novas raças iniciais.

## Raças iniciais

| Raça | Escala |
|---|---:|
| Humano | 1 |
| Elfo | 1.09375 |
| Fada | 0.78125 |
| Anão | 0.90625 |
| Draconato | 1 |
| Tiefling | 1 |

A escala altera tamanho e hitbox. A referência de 32 px é artística; não significa que a altura física vanilla seja exatamente 2 blocos. Não troca skins ou adiciona asas às raças iniciais.

## Lobisomem

A condição é adquirida pelo Dente de Lobisomem e preserva a raça base. Só se transforma automaticamente em mundos do tipo NORMAL, durante a noite de lua cheia (fase 0 do ciclo de 8 dias).

- Manhã, meio-dia e fim da tarde: aviso privado e pontada de meio coração. Se a vida estiver baixa, recupera até 4 corações antes da pontada. Cada etapa é registrada para evitar repetição ao reconectar.
- À noite: cena de 10 segundos, imóvel, de bruços (pose de natação/rastejar), náusea e animação de dor. A vida cai em pulsos e oscila entre 3 e 4 corações. Com pouca vida, o ciclo recupera gradualmente antes de voltar a causar dor.
- O dano dessa cena é controlado diretamente e não mata; ataques externos continuam podendo matar.
- Ao concluir, jogador e equipamentos ficam ocultos dos demais. Um lobo vanilla adulto ampliado (escala 1.6), silencioso e sem IA acompanha sua posição e rotação. É um modelo; golpes recebidos por ele são encaminhados ao jogador e passam pelos eventos normais de dano.
- Até o amanhecer: Velocidade II, Força I, Superpulo II e +5 corações máximos. O bônus usa modificador temporário identificado, sem sobrescrever a vida máxima base.
- Ao amanhecer: modelo e bônus somem. Morte, saída, teleporte e troca de mundo também limpam o estado temporário. Na mesma noite, ao retornar, a forma pode ser retomada sem repetir a cena já concluída.

## Vampiro

Adquirido pelas Presas de Vampiro. Na primeira aquisição, faz a cena de morte aparente: pose de bruços, imobilidade, náusea, pulsos e corações negros (Wither com dano vanilla cancelado). Condições de Vampiro já salvas pela V0.1.1 são consideradas adquiridas.

- Fome representa sede de sangue. Com sede crítica, os corações ficam negros, sem dano automático do Wither da habilidade.
- Ataques diretos com a mão principal vazia causam dano multiplicado por 4; uma mordida bem-sucedida pode curar até 2 corações. A alimentação tem intervalo padrão de 3 segundos.
- Jogador vivo: +8 pontos de fome; animal vivo: +3. Só recebe sangue se o alvo realmente perder vida. Escudo, absorção sem perda de vida, dano cancelado e modelos animais do plugin não alimentam.
- Carne crua comum: +2 de fome e pouca saturação. Outros alimentos comestíveis, inclusive assados/cozidos e carne podre, alimentam apenas 1 ponto e causam Fome por 20 segundos. Bebidas não comestíveis não são alimento de sangue.
- À noite em mundos NORMAL: Velocidade I, Visão Noturna e Superpulo I.
- Sol direto sem a proteção do Anel Diurno: dano a cada 2 segundos e aviso privado. Sombra, chuva e ambientes fechados protegem. O anel também é necessário na forma de morcego.

### Poderes

| Comando | Funcionamento |
|---|---|
| `/raca poder morcego` | Voa como morcego por até 30 s; consome 1 ponto de fome a cada 2 s; recarga 60 s |
| Agachar + clique direito com a mão principal vazia | Alterna a forma de morcego |
| `/raca poder predacao` | Prepara a próxima mordida em jogador: 3 s imóvel, 5 s de cegueira, Vampiro oculto por 6 s; recarga 60 s |
| `/raca poder compulsao` | Prepara a próxima mordida em jogador: aplica compulsão persistente; recarga 600 s |
| `/raca poder cancelar` | Cancela o poder preparado |

Predação e Compulsão exigem mordida com perda real de vida e PvP permitido. Não burlam cancelamentos normais de dano. Outro ataque liberta a vítima da paralisia; ela recebe 30 s de imunidade a nova captura. Vampiros resistem à compulsão de outros Vampiros.

Na forma de morcego não pode atacar, consumir ou interagir com itens/blocos. Receber dano ou atingir sede crítica encerra a forma; recebe 6 s de queda lenta para pousar. Teleporte, morte, saída ou mudança de modo de jogo limpam a forma. A visualização é uma entidade vanilla acompanhando o jogador oculto, não um resource pack ou skin.

### Compulsão permanente

A memória fica vinculada por UUID à vítima e ao(s) Vampiro(s). Sobrevive à morte e reinicialização. O nome conhecido do Vampiro é atualizado quando ele entra, acompanhando troca de nick.

O chat público é bloqueado quando contém termos configurados (vampirismo e variações, Drácula, sanguessuga etc.) ou nome do Vampiro associado a pistas como mordida, morcego ou sangue. Ignora acentos, pontuação intercalada e substituições numéricas comuns. Não promete reconhecer toda paráfrase humana.

A mensagem original inteira é cancelada. Só a vítima recebe uma frase sorteada, sem repetir a anterior: esquecimento, conspirações do Minecraft ou pensamentos absurdos. Nome sozinho, sangue e morcego sem associação continuam permitidos. **Comandos e mensagens privadas, inclusive contato com administração, não são interceptados.** Outros plugins que publiquem mensagens antes do cancelamento podem exigir ajuste de prioridade/integração.

### Bruxas, magos e anel diurno

Conceda `etherracesystem.magia` pelo LuckPerms ao papel apropriado. OP tem acesso por padrão. O ritual exige proximidade de até 5 blocos e consome os ingredientes configuráveis do executor.

| Ritual | Padrão |
|---|---|
| `/raca ritual anel <jogador>` | 8 barras de ouro + 1 lápis-lazúli → Anel Diurno |
| `/raca ritual memoria <jogador>` | 4 fragmentos de ametista + 1 balde de leite → remove toda a compulsão |

O console pode executar como administração, sem distância/ingredientes. O anel é validado por sua marca interna (PDC), não pelo nome. Com **Accessory 4.0.1 ativo**, equipe-o num slot com a regra de lore `[Ring]` do seu perfil. Com o Accessory ausente ou desativado, basta carregar o Anel Diurno no inventário, inclusive na barra rápida. Anéis dentro de recipientes não contam. Os anéis antigos carregados por Vampiros recebem a marca `[Ring]` automaticamente em até alguns segundos após a iniciação. O Accessory é opcional e não vem incluído. CMDs: Dente 263001, Presas 263002, Anel 263003. Texturas próprias e mappings Geyser ficam a cargo do resource pack do servidor.

## Administração e testes

OP ou `etherracesystem.admin`:

| Comando | Resultado |
|---|---|
| `/raca debug info [jogador]` | Diagnóstico de raça, condição e escala |
| `/raca debug lua [jogador]` | Fase lunar e horário do mundo (0 = cheia) |
| `/raca debug lobisomem [jogador]` | Cena + forma de lobo por 60 s, sem alterar condição salva |
| `/raca debug vampiro [jogador]` | Prévia da cena de iniciação, sem conceder condição |
| `/raca debug encerrar [jogador]` | Limpa cena, captura e forma atual; ciclo natural ainda pode retomar |
| `/raca debug testar <raça> [jogador]` | Testa escala racial sem salvar |
| `/raca debug restaurar [jogador]` | Restaura escala racial salva |
| `/raca set <jogador> <raça>` | Define raça |
| `/raca item <jogador> <lobisomem\|vampiro>` | Entrega relíquia |
| `/raca transformar <jogador> <lobisomem\|vampiro>` | Define condição; Vampiro inicia a cena |
| `/raca limpar <jogador>` | Apaga raça e condição; **não remove compulsão** |
| `/raca reload` | Limpa estados temporários, recarrega configuração e retoma regras naturais |

`/raca info` mostra sua própria condição. Consultar outros jogadores exige administração para não revelar identidades sobrenaturais.

## Validação e limites

A build usa Java 25 e a dependência fixa `paper-api:26.3.build.233-stable`. Os testes automatizados verificam limites de fase/horário lunar, ciclo de vida seguro e filtros da compulsão.

Validação visual e de jogabilidade exige dois clientes, incluindo Bedrock via Geyser: pose horizontal e câmera, modelos seguindo sem atraso, controle de voo, invisibilidade de equipamento, dano no modelo com proteções do servidor, alimentação e combate. A API do Paper força a pose do servidor; a perspectiva do próprio cliente pode diferir. Não se usa bloco falso nem se altera o terreno.

Journal em `jogadores.yml` permite restaurar voo, invisibilidade e efeitos anteriores após interrupção. Ao desligar normalmente, restaura estados; modificadores e entidades temporárias são removidos. Poções mais fortes de outros plugins não são enfraquecidas. Conflitos com plugins que controlem as mesmas poções, voo, pose ou visibilidade exigem teste no servidor.
