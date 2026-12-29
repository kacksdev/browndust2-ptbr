# Estado técnico e validação

Versão, cliente testado, resultados e limitações de cada distribuição ficam na [Release correspondente](https://github.com/kacksdev/browndust2-ptbr/releases). A identidade verificável do catálogo publicado está em [catalog/manifest.json](../catalog/manifest.json).

## Critérios da distribuição

- Extração incremental por chave e original, sem promover traduções de fontes alteradas por simples coincidência de ID.
- Catálogo consolidado, sem camadas obsoletas capazes de sobrescrever as traduções atuais.
- Verificação de JSON, chaves únicas, fonte, Unicode, músicas protegidas e hashes.
- Marcadores conferidos pelo mesmo PlaceholderValidator.cs usado pelo runtime.
- Testes do atualizador: compatibilidade por capacidades, catálogos defasados em clientes posteriores, downloads, arquivos externos, migração legada, transações interrompidas, rollback e restauração.
- Atualização do próprio aplicativo separada do catálogo, com executável verificado, backup, reinício e recuperação de falhas.
- Teste do artefato empacotado e execução real no cliente declarado antes da liberação.

Os relatórios públicos reproduzíveis sem arquivos do jogo são [audit-report.json](../catalog/audit-report.json) e [source-audit-report.json](../catalog/source-audit-report.json). As provas de execução real, os clientes e os limites estão nas notas da Release; relatórios históricos conservam sua versão em catalog/history/. A CI comprova que a ausência dessa qualificação continua recusando as correções escopadas. Consulte [Compilação e testes](./COMPILACAO.md).

O [manifesto do catálogo](../catalog/manifest.json) registra as retenções atuais; as linhas correspondentes preservam sua identidade e operação de manter o original. Conteúdo não utilizado e divergências entre fontes não são promovidos a revisão concluída por sucesso nos testes técnicos.

## Limites

Verificações estruturais não certificam o sentido de cada frase. As revisões e as verificações automatizadas não equivalem a revisão humana integral independente de cada entrada. Uma amostra visual confirma somente as telas observadas. Conteúdo novo, diferenças de contexto e mudanças internas podem exigir correções. O aplicativo não possui certificado comercial de assinatura de código.
