# Verificação, backups e recuperação

**Verificar** confere os arquivos gerenciados. **Reparar / Reinstalar** reaplica um pacote compatível. **Remover** recupera os originais preservados. **Versão anterior** retorna ao ponto local anterior disponível, quando o cliente e os backups permitem.

Feche o jogo antes de qualquer alteração. As operações mantêm um registro de progresso e backups verificados. Se uma operação for interrompida, reabra o launcher com o jogo fechado e o acesso restabelecido. Conclua a recuperação indicada antes de iniciar outra operação.

| Plataforma | Onde ficam os backups |
| --- | --- |
| PC | `%LOCALAPPDATA%\Kacks\BD2PTBR\instances`, separados por instalação do jogo. |
| Android | Armazenamento privado do launcher; uma atualização normal do APK preserva os dados. |

Não apague os backups, não limpe os dados e não desinstale o launcher Android enquanto depender dele para remover ou restaurar a tradução. Concluir a remoção da tradução vem antes de abandonar o aplicativo.

**Restaurar versão anterior não reverte a atualização oficial do jogo.** Mudança de cliente, arquivo alterado externamente, banco desconhecido ou backup corrompido podem bloquear a operação. Preserve o estado e envie um relato em vez de forçar cópias antigas.

O motor Android confirma os arquivos após a escrita e mantém um journal antes das alterações. Não há uma operação única atômica para todos os bancos: se o processo morrer, a recuperação é necessária. O sistema pode encerrar aplicativos em segundo plano; mantenha o launcher aberto enquanto ele trabalha.

Os controles abrangem os arquivos declarados pelo mod. Eles não são backup da conta do jogo, não garantem recuperação de um armazenamento danificado e não substituem o login ou a sincronização oficiais.
