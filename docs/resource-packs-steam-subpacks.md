# Resource packs: Steam Workshop e subpacks

## Caminho do usuário

Pacotes → Importar pacote → colar ID ou link do item da Steam Workshop →
Baixar da Steam. O pack entra como pacote de textura/fonte comum: liga/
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
SHA-1/CRC conferidos. Não usa conta nem chave de API do usuário.

Explorar também tem a fonte **Oficina Steam**, com busca e paginação.
A lista só mostra itens públicos do Terraria; a importação valida o
conteúdo antes de instalar. Texturas, fontes, sons e música são
aceitos; código é recusado. Estruturas variantes de pasta são
normalizadas e vários `pack.json` viram escolha de subpacks.

## Identidade dos subpacks

Pacote único mantém o uid de sempre (`steam-workshop:<id>` ou
autor+nome). Subpack de pacote múltiplo soma o caminho relativo à
identidade (`...:sub:<caminho>`): sem isso, subpacks do mesmo item Steam
teriam o mesmo uid e um sobrescreveria o outro. Reimportar o mesmo
pacote atualiza cada subpack no lugar.
