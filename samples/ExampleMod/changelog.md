# Novidades

## 0.46.1

- O nome agora é só Example Mod: a versão em JavaScript saiu do Bunny Loader.

## 0.46.0

- Corante de Exemplo: agora usa o próprio shader, o `ExampleEffect.fx` do
  tModLoader compilado para `.fxc`, que troca a cor da armadura a cada segundo.
- Animação de Morte de Exemplo: um NPC que, ao morrer, se desfaz aos poucos
  com uma borda rosa. É um `MiscShaderData` com textura de ruído, aplicado no
  `PreDraw` como nos mods do tModLoader.

## 0.45.0

- Aura do Chefe Minion: enquanto o Chefe Minion está vivo, anéis saem dele e o
  mundo em volta perde a cor, cada vez mais conforme ele perde vida (vermelho no
  segundo estágio). É um efeito `.fxc` compilado de HLSL, o mesmo tipo de
  arquivo dos mods do tModLoader, desenhado por um `FxcScreenEffect`.

## 0.44.0

- Botão Animado de Exemplo: um botão de toque com um círculo de carregamento
  que gira; tocar nele para e volta a girar o círculo.

## 0.43.1

- Relógio e placa de exemplo ganham o contorno de destaque com o cursor
  inteligente, como os do jogo.

## 0.43.0

- Arena de Exemplo: uma dimensão carregada de um arquivo `.wld`, com blocos e
  paredes de exemplo guardados nos arquivos `.bl` ao lado dele, e a chave que
  leva até ela.

## 0.42.0

- Duas dimensões: as Planícies de Exemplo, com tudo no padrão, e as Colinas
  Noturnas de Exemplo, com colinas, cavernas, minério, uma noite sem fim e uma
  transição que escurece a tela em vez da tela de carregamento.
- Chaves que levam a cada dimensão e trazem de volta.

## 0.41.0

- Areia de exemplo que cai, com a bola da pistola de areia e a vara que a move.
- Solução de exemplo e solução infernal para o Clentaminador.
- Cacto de exemplo, que nasce na areia de exemplo.
- Tintura e tintura de cabelo.
- Placa de pressão com peso.
- Pilar instável, que liga e desliga sozinho.
- Fósseis e paredes de fóssil que se convertem com as soluções do jogo.
- Duas invasões: Cruzada dos Paladinos e Legião da Sepultura, de Animatak_.

## 0.40.0

- Armas novas: mangual avançado, espada de golpe próprio, arma de projétil
  segurado, dardo que gruda, lança de justa, chicote avançado, foguetes e bomba
  com fragmentos.
- Rede, taco de golfe e espelho mágico de exemplo.
- Munições e buffs: flecha, bala de gravidade, munição própria, foguete, buff
  animado e esquiva.
- Acessórios e armadura: brincos com camada de desenho própria, informação no
  HUD, botões de construção, pulo múltiplo, asas de planar e elmo alto.
- Poses de vitória e câmera guiada.

## 0.39.0

- Estátua, armadilha, bloco faiscante, gema, erva com sementes e fogo vivo.
- Blocos animados, bloco inclinado que ativa fios e a malha ardente.
- Caixa de pesca, os três entulhos e a vitrine de `TileObjectData`.
- Árvores sacudidas soltam itens novos e os girassóis crescem no bloco de
  exemplo.

## 0.38.0

- Os móveis que faltavam: porta, mesa, privada, pia, relógio, plataforma,
  lustre com seis estilos e estandarte largo.
- A tocha, a tocha de água, a luminária e a fogueira, com chamas e partículas.
- Tochas de qualquer tipo no Extrator viram outras tochas.

## 0.37.0

- Os prefixos de exemplo: o Exemplar, o Exemplar Derivado e o Resistente
  Exemplar, para acessórios.
- O item de tooltips, com linhas coloridas e ícones de itens.
- A Alma de Exemplo, que flutua, anima e brilha no chão.
- A Barra de Exemplo, que se coloca no chão e troca no Extrator de Clorofita.
  A espada de energia agora pede 12 barras.

## 0.36.0

- As botas de exemplo, com todos os efeitos e o rastro de chamas.
- O recurso de exemplo: jogador, barra na tela, acessório, arma que gasta e
  coleta que cai dos inimigos.
- O dash do escudo, a fantasia do Quadrado, a barba, as asas desenhadas com
  brilho e o Ninho de Vespas.

## 0.35.0

- O lacaio e a sentinela de exemplo, com os cajados deles.
- O aviãozinho de papel e a luz irritante, com os itens e buffs deles.
- O carrinho de mina de exemplo, com as faíscas do Miaumiau e os sons do
  carrinho de pum.

## 0.34.0

- O lança-foguetes, que transforma o Foguete III em Miaumiau e usa o
  Lança-Foguetes do jogo para as outras munições.
- A arma de várias categorias, que recebe prefixos de corpo a corpo e de
  magia.
- A bola de golfe e o projétil animado avançado (com o item que o dispara).

## 0.33.0

- As armas corpo a corpo que são projéteis: espada curta, lança, mangual,
  ioiô, chicote e espada de energia, cada uma com o projétil dela.
- As ferramentas: picareta, martelo-machado e broca.
- A raridade de exemplo (e a de nível acima), que o ioiô usa, e o pó
  desenhado à mão que a picareta solta.

## 0.6.0

- A escopeta (`ExampleShotgun`, oito balas pelo `Shoot`), a metralhadora
  (`ExampleMinigun`, que poupa munição e atira sem ela com dez Exemplos de
  Item) e a espada de exemplo (`ExampleSword`, que põe fogo no golpe). O pó
  da espada e a raridade dela são os do jogo até o `ModDust` e o
  `ExampleModRarity` chegarem.
- A arma mágica de exemplo (`ExampleMagicWeapon`), que gasta metade da mana
  com pouca vida.

## 0.5.0

- A classe de dano de exemplo (`ExampleDamageClass`), a arma que a usa
  (`ExampleCustomDamageWeapon`) e o acessório de bônus por classe
  (`ExampleStatBonusAccessory`). O elmo e a espada usam `DamageClass`.

## 0.4.0

- A armadura de exemplo (elmo, peitoral e perneiras, com o bônus do
  conjunto), as asas e o escudo, com as texturas vestidas do ExampleMod.

## 0.3.0

- As receitas do ExampleMod (`ExampleRecipes`): grupos, condições, cópia de
  receita e os callbacks de consumo e de criação. O Exemplo de Item e a
  Espada têm as receitas deles.

## 0.2.0

- As traduções vão para `Localization/<idioma>_Mods.ExampleMod.hjson`, no
  formato do tModLoader.

## 0.1.0

- Primeira versão, com o loader de `ModItem` do C#: o Exemplo de Item e a
  Espada, com nome e descrição traduzidos.
