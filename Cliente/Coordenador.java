import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.Scanner;

public class Coordenador {
  public static void main(String[] args) {
    ArrayList<ConversaComTrabalhador> conversas = new ArrayList<>();
    boolean calibrado = false;
    double somaPesos = 0;

    try {
      if (args.length < 1)
        throw new Exception();

      if (args[0].contains(":")) {
        for (String arg : args) {
          String[] partes = arg.split(":");
          double peso = (partes.length == 3) ? Double.parseDouble(partes[2]) : 1.0;
          if (partes.length < 2 || partes.length > 3 || peso <= 0)
            throw new Exception();

          calibrado = (partes.length == 3);
          somaPesos += peso;
          conversas.add(new ConversaComTrabalhador(partes[0], Integer.parseInt(partes[1]), peso));
        }
      } else {
        calibrado = (args.length % 3 == 0) && (args.length % 2 != 0 || !args[3].matches("\\d+"));
        int passo = calibrado ? 3 : 2;
        if (args.length % passo != 0)
          throw new Exception();

        for (int i = 0; i < args.length; i += passo) {
          double peso = calibrado ? Double.parseDouble(args[i + 2]) : 1.0;
          if (peso <= 0)
            throw new Exception();

          somaPesos += peso;
          conversas.add(new ConversaComTrabalhador(args[i], Integer.parseInt(args[i + 1]), peso));
        }
      }

      for (ConversaComTrabalhador c : conversas)
        c.setPeso(c.getPeso() / somaPesos);
    } catch (Exception erro) {
      System.err.println("Uso esperado: java Coordenador host:porta[:peso] [host:porta[:peso] ...]");
      System.err.println("Exemplo:      java Coordenador 127.0.0.1:3000 127.0.0.1:3001\n");
      return;
    }

    Scanner sc = new Scanner(System.in);

    System.out.println("Tamanho do vetor (<= 0 para 500.000.000):");
    int n = sc.nextInt();
    if (n <= 0)
      n = 500_000_000;

    System.out.println("Gerar aleatoriamente (1) ou digitar manualmente (2)?");
    int opcaoPreenchimento = sc.nextInt();
    if (opcaoPreenchimento != 1 && opcaoPreenchimento != 2) {
      System.err.println("Opcao invalida!");
      sc.close();
      return;
    }

    for (ConversaComTrabalhador c : conversas) {
      try {
        c.conectar();
        System.out.println("Conectado em " + c.getEndereco());
      } catch (Exception erro) {
        System.err.println("Falha ao conectar em " + c.getEndereco());
        for (ConversaComTrabalhador ativo : conversas)
          ativo.encerrarConexao();
        sc.close();
        return;
      }
    }

    int opcao = -1;
    while (opcao != 2) {
      System.out.println("\n1 - Calibrar maquinas");
      System.out.println("2 - Iniciar ordenacao");
      System.out.println("0 - Sair");
      opcao = sc.nextInt();

      if (opcao == 0) {
        for (ConversaComTrabalhador c : conversas)
          c.encerrarConexao();
        sc.close();
        return;
      } else if (opcao == 1) {
        byte[] vetorTeste = new byte[Math.min(5_000_000, Math.max(1000, n))];
        new Random().nextBytes(vetorTeste);

        ArrayList<Thread> threadsCalib = new ArrayList<>();
        for (ConversaComTrabalhador c : conversas) {
          Thread t = c.prepararCalibragem(vetorTeste);
          threadsCalib.add(t);
          t.start();
        }

        double somaVel = 0;
        for (int i = 0; i < conversas.size(); i++) {
          try {
            threadsCalib.get(i).join();
          } catch (InterruptedException erro) {
          }

          ConversaComTrabalhador c = conversas.get(i);
          if (!c.deuCerto()) {
            System.err.println("Falha na calibragem de " + c.getEndereco());
            for (ConversaComTrabalhador ativo : conversas)
              ativo.encerrarConexao();
            sc.close();
            return;
          }
          somaVel += 1.0 / Math.max(1L, c.getTempoServidorMs());
          System.out.println(c.getEndereco() + " -> " + c.getTempoServidorMs() + " ms");
        }

        for (ConversaComTrabalhador c : conversas) {
          double vel = 1.0 / Math.max(1L, c.getTempoServidorMs());
          c.setPeso(vel / somaVel);
          System.out.printf("%s -> peso: %.2f%%%n", c.getEndereco(), c.getPeso() * 100);
        }
        calibrado = true;
      } else if (opcao != 2) {
        System.out.println("Opcao invalida!");
      }
    }

    if (!calibrado && conversas.size() > 1)
      System.out.println("Aviso: maquinas nao calibradas, dividindo igualmente.");

    long inicioTotal = System.currentTimeMillis();

    // 1. Geracao do vetor
    long inicioEtapa = System.currentTimeMillis();
    byte[] vetorInicial = new byte[n];
    if (opcaoPreenchimento == 2) {
      for (int i = 0; i < n; i++) {
        System.out.println("Digite o numero [" + i + "]:");
        vetorInicial[i] = sc.nextByte();
      }
    } else {
      Random rand = new Random();
      for (int i = 0; i < n; i++)
        vetorInicial[i] = (byte) rand.nextInt(128);
    }
    sc.close();
    long tempoGeracao = System.currentTimeMillis() - inicioEtapa;
    System.out.println("Vetor gerado em " + tempoGeracao + " ms.");

    // 2. Divisao proporcional e ordenacao inicial
    inicioEtapa = System.currentTimeMillis();
    int quantos = conversas.size();
    int inicio = 0;
    ArrayList<Thread> threads = new ArrayList<>();

    for (int i = 0; i < quantos; i++) {
      ConversaComTrabalhador c = conversas.get(i);
      int qntEls = (i == quantos - 1) ? (n - inicio) : (int) Math.round(n * c.getPeso());

      if (i < quantos - 1) {
        int minRestante = (quantos - 1) - i;
        if (qntEls < 1 && n >= quantos)
          qntEls = 1;
        if (inicio + qntEls > n - minRestante)
          qntEls = Math.max(0, (n - minRestante) - inicio);
      }

      byte[] fatia = Arrays.copyOfRange(vetorInicial, inicio, inicio + qntEls);
      inicio += qntEls;

      System.out.println("Enviando " + qntEls + " elementos para " + c.getEndereco());
      Thread t = c.prepararOrdenacao(fatia);
      threads.add(t);
      t.start();
    }
    vetorInicial = null;

    for (int i = 0; i < quantos; i++) {
      try {
        threads.get(i).join();
      } catch (InterruptedException erro) {
      }

      ConversaComTrabalhador c = conversas.get(i);
      if (!c.deuCerto()) {
        System.err.println("\nUm trabalhador falhou na ordenacao: " + c.getEndereco());
        for (ConversaComTrabalhador ativo : conversas)
          ativo.encerrarConexao();
        return;
      }
      System.out.println(c.getEndereco() + " ordenou em " + c.getTempoRedeETarefaMs() + " ms");
    }
    long tempoOrdenacao = System.currentTimeMillis() - inicioEtapa;

    // 3. Arvore de merge distribuido
    inicioEtapa = System.currentTimeMillis();
    ArrayList<ConversaComTrabalhador> ativos = new ArrayList<>(conversas);
    int rodada = 1;

    while (ativos.size() > 1) {
      int pares = ativos.size() / 2;
      ArrayList<ConversaComTrabalhador> proximos = new ArrayList<>();
      threads.clear();

      System.out.println("\nRodada de merge " + rodada + " (" + ativos.size() + " ativos):");
      for (int i = 0; i < pares; i++) {
        ConversaComTrabalhador receptor = ativos.get(i * 2);
        ConversaComTrabalhador doador = ativos.get(i * 2 + 1);
        System.out.println(receptor.getEndereco() + " <- merge com " + doador.getEndereco());

        proximos.add(receptor);
        Thread t = receptor.prepararMergeComDoador(doador);
        threads.add(t);
        t.start();
      }

      if (ativos.size() % 2 != 0)
        proximos.add(ativos.get(ativos.size() - 1));

      for (int i = 0; i < pares; i++) {
        try {
          threads.get(i).join();
        } catch (InterruptedException erro) {
        }

        ConversaComTrabalhador receptor = proximos.get(i);
        if (!receptor.deuCerto()) {
          System.err.println("\nFalha no merge em " + receptor.getEndereco());
          for (ConversaComTrabalhador ativo : proximos)
            ativo.encerrarConexao();
          return;
        }
        System.out.println(receptor.getEndereco() + " concluiu merge em " + receptor.getTempoRedeETarefaMs() + " ms");
      }

      ativos = proximos;
      rodada++;
    }
    long tempoMerge = System.currentTimeMillis() - inicioEtapa;

    // 4. Coleta do vetor final
    inicioEtapa = System.currentTimeMillis();
    ConversaComTrabalhador ultimo = ativos.get(0);
    Thread tFinal = ultimo.prepararColetaFinal();
    tFinal.start();
    try {
      tFinal.join();
    } catch (InterruptedException erro) {
    }

    byte[] vetorFinal = ultimo.getVetorSaida();
    if (!ultimo.deuCerto() || vetorFinal == null) {
      System.err.println("\nFalha ao obter vetor final de " + ultimo.getEndereco());
      return;
    }
    long tempoColeta = System.currentTimeMillis() - inicioEtapa;

    // 5. Conferencia e tempos
    boolean ordenado = true;
    for (int i = 0; i < vetorFinal.length - 1; i++) {
      if (vetorFinal[i] > vetorFinal[i + 1]) {
        ordenado = false;
        break;
      }
    }

    int amostra = Math.min(10, vetorFinal.length);
    System.out.println("\nGeracao:   " + tempoGeracao + " ms");
    System.out.println("Ordenacao: " + tempoOrdenacao + " ms");
    System.out.println("Merge:     " + tempoMerge + " ms");
    System.out.println("Coleta:    " + tempoColeta + " ms");
    System.out.println("Total:     " + (System.currentTimeMillis() - inicioTotal) + " ms");
    System.out.println("Tamanho:   " + vetorFinal.length);
    System.out.println("Ordenado:  " + (ordenado ? "SIM" : "NAO"));
    System.out.println("Primeiros: " + Arrays.toString(Arrays.copyOfRange(vetorFinal, 0, amostra)));
    System.out.println("Ultimos:   "
        + Arrays.toString(Arrays.copyOfRange(vetorFinal, vetorFinal.length - amostra, vetorFinal.length)));
  }
}