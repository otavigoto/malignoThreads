import java.util.*;
import Servidores.*;

public class Coordenador {
  private static final int TAMANHO_PADRAO = 500_000_000;
  private static final int TAMANHO_CALIBRAGEM = 5_000_000;

  public static void main(String[] args) {
    List<ConversaComTrabalhador> trabalhadores;
    boolean pesosDefinidosEstaticamente;

    try {
      ResultadoParseArgs parsed = interpretarArgumentos(args);
      trabalhadores = parsed.trabalhadores;
      pesosDefinidosEstaticamente = parsed.modoEstatico;
    } catch (Exception e) {
      System.err.println("Argumentos inválidos: " + e.getMessage());
      System.err.println("Formas aceitas:");
      System.err.println("  java Coordenador host1:porta1 host2:porta2 ...");
      System.err.println("  java Coordenador host1:porta1:pct1 host2:porta2:pct2 ...");
      System.err.println("  java Coordenador <IP1> <PORTA1> <IP2> <PORTA2> ...");
      System.err.println("  java Coordenador <IP1> <PORTA1> <PCT1> <IP2> <PORTA2> <PCT2> ...");
      return;
    }

    Scanner sc = new Scanner(System.in);

    // 1. Pergunta tamanho e modo de preenchimento (Item 1a e Item 2 da atividade)
    System.out.println("=== CLIENTE COORDENADOR - ORDENAÇÃO DISTRIBUÍDA ===");
    System.out.println("Escolha o tamanho do vetor (se <= 0, será usado o padrão de " + TAMANHO_PADRAO + "):");
    int tamanho = sc.nextInt();
    if (tamanho <= 0) {
      tamanho = TAMANHO_PADRAO;
    }

    System.out.println("Quer gerar números aleatórios (1) ou digitar manualmente (2)?");
    int resp = sc.nextInt();
    if (resp != 1 && resp != 2) {
      System.out.println("Resposta inválida! Finalizando...");
      sc.close();
      return;
    }

    // 2. Solicita conexão com os servidores informados em args
    System.out.println("\nConectando aos " + trabalhadores.size() + " servidores...");
    for (ConversaComTrabalhador t : trabalhadores) {
      try {
        t.conectar();
        System.out.printf(" -> Conectado em %s (Peso atual: %.2f%%)%n",
            t.getEndereco(), t.getPeso() * 100.0);
      } catch (Exception e) {
        System.err.println("Falha ao conectar em " + t.getEndereco() + ": " + e.getMessage());
        encerrarTodos(trabalhadores);
        sc.close();
        return;
      }
    }

    // 3. Menu de calibragem / início da ordenação distribuída
    boolean calibrado = pesosDefinidosEstaticamente;
    while (true) {
      System.out.println("\n--- MENU DO COORDENADOR ---");
      System.out.println("1 - Calibrar máquinas (Calibragem Dinâmica)");
      System.out.println("2 - Iniciar Ordenação e Merge Distribuído");
      System.out.println("0 - Cancelar e encerrar servidores");
      System.out.print("> ");
      int opcao = sc.nextInt();

      if (opcao == 1) {
        if (!calibrarMaquinas(trabalhadores, tamanho)) {
          encerrarTodos(trabalhadores);
          sc.close();
          return;
        }
        calibrado = true;
      } else if (opcao == 2) {
        if (!calibrado && trabalhadores.size() > 1) {
          System.out.println("[AVISO] Máquinas não calibradas. Dividindo o vetor em partes iguais.");
        }
        executarPipelineDistribuido(sc, trabalhadores, tamanho, resp);
        break;
      } else if (opcao == 0) {
        System.out.println("Encerrando servidores...");
        encerrarTodos(trabalhadores);
        break;
      } else {
        System.out.println("Opção inválida!");
      }
    }

    sc.close();
  }

  private static boolean calibrarMaquinas(List<ConversaComTrabalhador> trabalhadores, int tamanhoVetorPrincipal) {
    int tamanhoTeste = Math.min(TAMANHO_CALIBRAGEM, Math.max(1000, tamanhoVetorPrincipal));
    System.out.printf("\n[CALIBRAGEM] Gerando vetor de teste com %,d elementos...%n", tamanhoTeste);

    byte[] vetorTeste = new byte[tamanhoTeste];
    new Random().nextBytes(vetorTeste);

    List<Thread> threads = new ArrayList<>();
    for (ConversaComTrabalhador t : trabalhadores) {
      Thread th = t.prepararCalibragem(vetorTeste);
      threads.add(th);
      th.start();
    }

    double somaVelocidades = 0.0;
    double[] velocidades = new double[trabalhadores.size()];

    for (int i = 0; i < trabalhadores.size(); i++) {
      try {
        threads.get(i).join();
      } catch (InterruptedException ignored) {
      }

      ConversaComTrabalhador t = trabalhadores.get(i);
      if (!t.deuCerto()) {
        System.err.println("[ERRO] Falha durante calibragem em " + t.getEndereco());
        return false;
      }

      long tempoMs = Math.max(1L, t.getTempoServidorMs());
      velocidades[i] = 1.0 / tempoMs;
      somaVelocidades += velocidades[i];

      System.out.printf(" -> %s ordenou o teste em %d ms (Total c/ rede: %d ms)%n",
          t.getEndereco(), t.getTempoServidorMs(), t.getTempoRedeETarefaMs());
    }

    System.out.println("[CALIBRAGEM] Pesos proporcionais calculados:");
    for (int i = 0; i < trabalhadores.size(); i++) {
      double novoPeso = velocidades[i] / somaVelocidades;
      trabalhadores.get(i).setPeso(novoPeso);
      System.out.printf(" -> %s: %.2f%%%n", trabalhadores.get(i).getEndereco(), novoPeso * 100.0);
    }

    return true;
  }

  private static void executarPipelineDistribuido(Scanner sc, List<ConversaComTrabalhador> trabalhadores, int tamanho,
      int tipoPreenchimento) {
    long inicioTotal = System.currentTimeMillis();

    // Etapa 1: Geração do vetor no Cliente
    long inicioGeracao = System.currentTimeMillis();
    byte[] vetorInicial = new byte[tamanho];

    if (tipoPreenchimento == 2) {
      for (int i = 0; i < tamanho; i++) {
        System.out.println("Escolha um número [" + i + "]:");
        vetorInicial[i] = sc.nextByte();
      }
    } else {
      Random rand = new Random();
      for (int i = 0; i < tamanho; i++) {
        vetorInicial[i] = (byte) rand.nextInt(128);
      }
      System.out.println("\nNúmeros adicionados aleatoriamente.");
    }
    long fimGeracao = System.currentTimeMillis();
    System.out.printf("[LOG - GERAÇÃO] Vetor de %,d elementos criado em %d ms.%n",
        tamanho, (fimGeracao - inicioGeracao));

    // Etapa 2: Particionamento proporcional e envio para ordenação inicial paralela
    long inicioOrdenacao = System.currentTimeMillis();
    int qtdMaquinas = trabalhadores.size();
    int inicioFatia = 0;
    List<Thread> threadsOrdenacao = new ArrayList<>();

    System.out.println("\n[LOG - ORDENAÇÃO INICIAL] Distribuindo fatias proporcionais...");
    for (int i = 0; i < qtdMaquinas; i++) {
      ConversaComTrabalhador t = trabalhadores.get(i);
      int qntEls;

      if (i == qtdMaquinas - 1) {
        qntEls = tamanho - inicioFatia;
      } else {
        qntEls = (int) Math.round(tamanho * t.getPeso());
        int restantesMinimos = (qtdMaquinas - 1) - i;
        if (qntEls < 1 && tamanho >= qtdMaquinas)
          qntEls = 1;
        if (inicioFatia + qntEls > tamanho - restantesMinimos)
          qntEls = Math.max(0, (tamanho - restantesMinimos) - inicioFatia);
      }

      byte[] fatia = Arrays.copyOfRange(vetorInicial, inicioFatia, inicioFatia + qntEls);
      inicioFatia += qntEls;

      System.out.printf(" -> Enviando %,d elementos (%.2f%%) para %s%n",
          qntEls, (qntEls * 100.0 / tamanho), t.getEndereco());

      Thread th = t.prepararOrdenacao(fatia);
      threadsOrdenacao.add(th);
      th.start();
    }

    // Libera o vetor gigante não-ordenado da RAM do cliente
    vetorInicial = null;
    System.gc();

    for (int i = 0; i < qtdMaquinas; i++) {
      try {
        threadsOrdenacao.get(i).join();
      } catch (InterruptedException ignored) {
      }

      ConversaComTrabalhador t = trabalhadores.get(i);
      if (!t.deuCerto()) {
        System.err.println("[ERRO FATAL] Servidor " + t.getEndereco() + " falhou na ordenação inicial.");
        encerrarTodos(trabalhadores);
        return;
      }
      System.out.printf(" <- %s finalizou ordenação inicial (c/ rede: %d ms)%n",
          t.getEndereco(), t.getTempoRedeETarefaMs());
    }
    long fimOrdenacao = System.currentTimeMillis();
    System.out.printf("[LOG - ORDENAÇÃO INICIAL] Concluída em %d ms.%n", (fimOrdenacao - inicioOrdenacao));

    // Etapa 3: Árvore de Redução de Merge Distribuído
    long inicioMerges = System.currentTimeMillis();
    List<ConversaComTrabalhador> ativos = new ArrayList<>(trabalhadores);
    int rodada = 1;

    while (ativos.size() > 1) {
      long inicioRodada = System.currentTimeMillis();
      int pares = ativos.size() / 2;

      System.out.printf("\n[LOG - MERGE RODADA %d] Ativos: %d -> Reduzindo para %d%n",
          rodada, ativos.size(), (ativos.size() + 1) / 2);

      List<ConversaComTrabalhador> proximosAtivos = new ArrayList<>();
      List<ConversaComTrabalhador> receptoresRodada = new ArrayList<>();
      List<Thread> threadsRodada = new ArrayList<>();

      for (int i = 0; i < pares; i++) {
        ConversaComTrabalhador receptor = ativos.get(i * 2);
        ConversaComTrabalhador doador = ativos.get(i * 2 + 1);

        System.out.printf(" -> %s vai intercalar seu bloco com o de %s (doador será encerrado)%n",
            receptor.getEndereco(), doador.getEndereco());

        Thread th = receptor.prepararMergeComDoador(doador);
        threadsRodada.add(th);
        receptoresRodada.add(receptor);
        proximosAtivos.add(receptor);
        th.start();
      }

      if (ativos.size() % 2 != 0) {
        ConversaComTrabalhador sobrando = ativos.get(ativos.size() - 1);
        System.out.println(" -> " + sobrando.getEndereco() + " avança direto para a próxima rodada.");
        proximosAtivos.add(sobrando);
      }

      for (int i = 0; i < threadsRodada.size(); i++) {
        try {
          threadsRodada.get(i).join();
        } catch (InterruptedException ignored) {
        }

        ConversaComTrabalhador receptor = receptoresRodada.get(i);
        if (!receptor.deuCerto()) {
          System.err.println("[ERRO FATAL] Falha no merge da rodada " + rodada + " em " + receptor.getEndereco());
          encerrarTodos(proximosAtivos);
          return;
        }
        System.out.printf(" <- %s concluiu merge da rodada %d (%d ms)%n",
            receptor.getEndereco(), rodada, receptor.getTempoRedeETarefaMs());
      }

      long fimRodada = System.currentTimeMillis();
      System.out.printf("[LOG - MERGE RODADA %d] Concluída em %d ms.%n", rodada, (fimRodada - inicioRodada));

      ativos = proximosAtivos;
      rodada++;
    }
    long fimMerges = System.currentTimeMillis();

    // Etapa 4: Coleta do vetor final consolidado no último servidor ativo e
    // encerramento
    long inicioColeta = System.currentTimeMillis();
    ConversaComTrabalhador campeao = ativos.get(0);
    System.out.println("\n[LOG - COLETA FINAL] Solicitando resultado final de " + campeao.getEndereco() + "...");

    Thread thColeta = campeao.prepararColetaFinal();
    thColeta.start();
    try {
      thColeta.join();
    } catch (InterruptedException ignored) {
    }

    if (!campeao.deuCerto() || campeao.getVetorSaida() == null) {
      System.err.println("[ERRO FATAL] Não foi possível obter o vetor final de " + campeao.getEndereco());
      return;
    }

    byte[] vetorFinal = campeao.getVetorSaida();
    long fimColeta = System.currentTimeMillis();
    long fimTotal = System.currentTimeMillis();

    // Etapa 5: Validação e métricas finais
    System.out.println("\n=== RESUMO DA EXECUÇÃO DISTRIBUÍDA ===");
    System.out.println("Tempo de geração do vetor:       " + (fimGeracao - inicioGeracao) + " ms");
    System.out.println("Tempo de ordenação inicial:      " + (fimOrdenacao - inicioOrdenacao) + " ms");
    System.out.println("Tempo das rodadas de merge:      " + (fimMerges - inicioMerges) + " ms");
    System.out.println("Tempo de coleta final:           " + (fimColeta - inicioColeta) + " ms");
    System.out.println("TEMPO TOTAL DE EXECUÇÃO:         " + (fimTotal - inicioTotal) + " ms");
    System.out.println("Tamanho do vetor final:          " + vetorFinal.length + " elementos");
    System.out.println("Vetor perfeitamente ordenado?    " + (estaOrdenado(vetorFinal) ? "SIM" : "NÃO"));

    exibirAmostra(vetorFinal);
  }

  private static boolean estaOrdenado(byte[] v) {
    for (int i = 0; i < v.length - 1; i++) {
      if (v[i] > v[i + 1]) {
        System.err.printf("Inconsistência no índice %d: %d > %d%n", i, v[i], v[i + 1]);
        return false;
      }
    }
    return true;
  }

  private static void exibirAmostra(byte[] v) {
    int n = Math.min(10, v.length);
    System.out.print("Primeiros " + n + " elementos: [");
    for (int i = 0; i < n; i++) {
      System.out.print(v[i] + (i < n - 1 ? ", " : ""));
    }
    System.out.println("]");

    System.out.print("Últimos " + n + " elementos:   [");
    for (int i = v.length - n; i < v.length; i++) {
      System.out.print(v[i] + (i < v.length - 1 ? ", " : ""));
    }
    System.out.println("]");
  }

  private static void encerrarTodos(List<ConversaComTrabalhador> lista) {
    for (ConversaComTrabalhador t : lista) {
      t.encerrarConexao();
    }
  }

  private static class ResultadoParseArgs {
    List<ConversaComTrabalhador> trabalhadores;
    boolean modoEstatico;

    ResultadoParseArgs(List<ConversaComTrabalhador> trabalhadores, boolean modoEstatico) {
      this.trabalhadores = trabalhadores;
      this.modoEstatico = modoEstatico;
    }
  }

  private static ResultadoParseArgs interpretarArgumentos(String[] args) throws Exception {
    if (args.length < 1)
      throw new Exception("Nenhum servidor informado.");

    List<ConversaComTrabalhador> lista = new ArrayList<>();

    // Formato 1: host:porta ou host:porta:percentual
    if (args[0].contains(":")) {
      boolean temPercentual = args[0].split(":").length == 3;
      double[] pesos = new double[args.length];
      double soma = 0;

      for (int i = 0; i < args.length; i++) {
        String[] partes = args[i].split(":");
        if (temPercentual && partes.length != 3)
          throw new Exception("Misture apenas formatos iguais (host:porta:percentual).");
        if (!temPercentual && partes.length != 2)
          throw new Exception("Formato esperado: host:porta");

        pesos[i] = temPercentual ? Double.parseDouble(partes[2]) : 1.0;
        if (pesos[i] <= 0)
          throw new Exception("Peso deve ser positivo.");
        soma += pesos[i];
      }

      for (int i = 0; i < args.length; i++) {
        String[] partes = args[i].split(":");
        lista.add(new ConversaComTrabalhador(partes[0], Integer.parseInt(partes[1]), pesos[i] / soma));
      }
      return new ResultadoParseArgs(lista, temPercentual);
    }

    // Formato 2 (do guia PDF): <IP> <PORTA> ou <IP> <PORTA> <PERCENTUAL>
    boolean div2 = (args.length % 2 == 0);
    boolean div3 = (args.length % 3 == 0);
    if (!div2 && !div3)
      throw new Exception("Quantidade de parâmetros inválida.");

    boolean modoEstatico;
    if (div2 && div3) {
      try {
        Integer.parseInt(args[3]);
        modoEstatico = false; // args[3] é PORTA_2
      } catch (NumberFormatException e) {
        modoEstatico = true; // args[3] é IP_2
      }
    } else {
      modoEstatico = div3;
    }

    if (modoEstatico) {
      int qtd = args.length / 3;
      double[] pesos = new double[qtd];
      double soma = 0;

      for (int i = 0; i < qtd; i++) {
        pesos[i] = Double.parseDouble(args[i * 3 + 2]);
        if (pesos[i] <= 0)
          throw new Exception("Percentual deve ser positivo.");
        soma += pesos[i];
      }

      for (int i = 0; i < qtd; i++) {
        lista.add(new ConversaComTrabalhador(args[i * 3], Integer.parseInt(args[i * 3 + 1]), pesos[i] / soma));
      }
    } else {
      int qtd = args.length / 2;
      for (int i = 0; i < qtd; i++) {
        lista.add(new ConversaComTrabalhador(args[i * 2], Integer.parseInt(args[i * 2 + 1]), 1.0 / qtd));
      }
    }

    return new ResultadoParseArgs(lista, modoEstatico);
  }
}