# Resource packs: Steam Workshop e subpacks

## Caminho do usuário

Explorar → Oficina Steam → buscar o pack pelo nome → Baixar da Steam.
O pack entra como pacote de textura/fonte comum: liga/
desliga, ordem de prioridade e página do pacote funcionam como nos demais,
com link para a página da Steam.

Se o zip (da Steam ou de arquivo) tiver vários `pack.json`, abre a escolha
de subpacks: cada um marcado instala como pacote próprio, na ordem da
lista (primeiro = maior prioridade de textura). Reimportar o mesmo pacote
vem com os já instalados marcados, substituindo no lugar e mantendo
ligado/desligado e posição. Subpack inválido aparece com o motivo e não
pode ser marcado; os outros instalam normalmente.

## Como baixa sem login nem chave

`POST https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/`
é público e não pede chave de API. Antes de baixar, o app confere:

- item existe, é público, não banido e `consumer_app_id == 105600`
  (Terraria); item de outro jogo é recusado pelo nome;
- `file_url` presente, em host de CDN da Steam
  (`*.steamusercontent.com`, `steamusercontent-a.akamaihd.net`,
  `*.steamstatic.com`), sempre via HTTPS (http do mesmo host sobe para
  https); redirecionamento só para o mesmo tipo de host, no máximo 5;
- `file_size` entre 1 byte e 512 MB; o download confere tamanho exato,
  assinatura de zip, timeouts (15 s conectar / 30 s ler) e teto de
  10 minutos;
- o conteúdo só instala como resource pack de textura/fonte: zip com
  manifest de mod/código vindo da Steam é recusado, mesmo disfarçado;
- se o `workshop.json` do pacote apontar para outro item, recusa; se
  faltar, grava o ID confirmado (identidade e link estáveis).

A extração de qualquer pacote importado agora tem limites nomeados:
30 mil entradas, 512 MB por arquivo, 2 GB descompactado, 512 MB
compactado, e caminho fora da pasta (zip slip) recusado.

## Item sem file_url e Oficina Steam

Quando o item não tem `file_url`, o download usa SteamPipe anônimo:
login anônimo, chave do depot, manifest e chunks da CDN Steam, com
SHA-1/CRC conferidos. Não usa conta nem chave de API do usuário. São 4
chunks por vez, e dá para cancelar enquanto baixa.

O baixador é um só (`PackageDownloads`) para a Oficina, o catálogo e os
pacotes que vêm no app; cada origem é um `PackageSource` com três passos:
baixar, instalar e descartar. Cada pacote tem o próprio estado: até 3
baixam ao mesmo tempo e o resto espera na fila. A instalação é uma por
vez. Pergunta (subpacks ou atualização) de um pacote não segura os outros;
cada pacote é extraído em `.import/<uuid>`.

Importar arquivos é uma fila à parte, um arquivo por vez. As duas seguem
com o app em segundo plano: `DownloadService` e `ImportService` (serviços
em primeiro plano, `dataSync`) mantêm o processo vivo, cada um com a sua
notificação (`WorkNotice`). Pacote com menos de 5 MB não aparece na
notificação nem liga o serviço; sem a permissão de notificação, tudo segue
igual.

Textos de `Localization` não são usados: pack só de tradução é recusado
ao ler o manifest, antes de baixar; pack misto instala o resto e avisa.

A fonte **Oficina Steam** do Explorar tem busca por nome, filtro pelas
tags oficiais da Steam para resource packs (várias marcadas = o pack tem
todas), ordenação, total de resultados e paginação. A busca, as tags e a
ordem vão para a Steam (`searchtext`, `requiredtags[]`, `browsesort`);
mundos são excluídos por tag. A lista sai do JSON da página
(`valve-ssr-data`); se o formato mudar, o app volta a ler os links.
Só entram itens públicos do Terraria; a importação valida o
conteúdo antes de instalar. Texturas, fontes, sons e música são
aceitos; código é recusado. Texturas `.xnb` em `Content/Images` (Color,
DXT1, DXT3, DXT5) viram PNG na importação, sem alfa pré-multiplicado;
se houver PNG com o mesmo nome, vale o PNG. Estruturas variantes de pasta são
normalizadas e vários `pack.json` viram escolha de subpacks.

## Identidade dos subpacks

Pacote único mantém o uid de sempre (`steam-workshop:<id>` ou
autor+nome). Subpack de pacote múltiplo soma o caminho relativo à
identidade (`...:sub:<caminho>`): sem isso, subpacks do mesmo item Steam
teriam o mesmo uid e um sobrescreveria o outro. Reimportar o mesmo
pacote atualiza cada subpack no lugar.
