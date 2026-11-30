
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Vector;

public class SupervisoraDeConexao extends Thread {
    private Parceiro usuario;
    private Socket conexao;
    private ArrayList<Parceiro> usuarios;

    // Guarda o vetor já ordenado na memória RAM desta máquina.
    // Assim, nas próximas etapas de merge, não precisamos receber o vetor inteiro
    // de novo pela rede.
    private byte[] vetorEmMemoria = null;

    public SupervisoraDeConexao(Socket conexao, ArrayList<Parceiro> usuarios) throws Exception {
        if (conexao == null)
            throw new Exception("Conexao ausente");
        if (usuarios == null)
            throw new Exception("Usuarios ausentes");

        this.conexao = conexao;
        this.usuarios = usuarios;
    }

    public void run() {
        ObjectOutputStream transmissor;
        try {
            transmissor = new ObjectOutputStream(this.conexao.getOutputStream());
        } catch (Exception erro) {
            return;
        }

        ObjectInputStream receptor = null;
        try {
            receptor = new ObjectInputStream(this.conexao.getInputStream());
        } catch (Exception err0) {
            try {
                transmissor.close();
            } catch (Exception falha) {
            } // so tentando fechar antes de acabar a thread

            return;
        }

        try {
            this.usuario = new Parceiro(this.conexao, receptor, transmissor);
        } catch (Exception erro) {
        } // sei que passei os parametros corretos

        try {
            synchronized (this.usuarios) {
                this.usuarios.add(this.usuario);
            }

            for (;;) {
                Comunicado comunicado = this.usuario.envie();

                if (comunicado == null)
                    return;

                // Etapa de calibragem: o cliente manda um vetor pequeno só para testar a
                // velocidade desta máquina.
                // A gente ordena usando todas as threads, cronometra e devolve esse tempo para
                // o cliente calcular os pesos.
                else if (comunicado instanceof PedidoDeCalibragem) {
                    PedidoDeCalibragem pedido = (PedidoDeCalibragem) comunicado;
                    byte[] vetorTeste = pedido.getVetor();
                    System.out.println("[Calibragem] Recebido vetor de " + vetorTeste.length + " elementos.");

                    long inicio = System.currentTimeMillis();
                    this.ordenarParalelo(vetorTeste);
                    long tempoGasto = System.currentTimeMillis() - inicio;

                    System.out.println("[Calibragem] Concluida em " + tempoGasto + " ms.");
                    this.usuario.receba(new TempoLevado(tempoGasto));
                }

                // Etapa principal de ordenação: recebe a fatia real que coube a este servidor,
                // ordena em paralelo, salva o resultado no atributo vetorEmMemoria e avisa o
                // cliente que terminou.
                else if (comunicado instanceof PedidoDeOrdenacao) {
                    PedidoDeOrdenacao pedido = (PedidoDeOrdenacao) comunicado;
                    byte[] vetorRecebido = pedido.getVetor();

                    System.out.println("[Ordenacao] Recebido vetor de " + vetorRecebido.length + " elementos.");

                    long inicio = System.currentTimeMillis();
                    this.vetorEmMemoria = this.ordenarParalelo(vetorRecebido);
                    long tempoGasto = System.currentTimeMillis() - inicio;

                    System.out.println("[Ordenacao] Concluida em " + tempoGasto + " ms. Vetor mantido em memoria.");
                    this.usuario.receba(new OrdenacaoPronta());
                }

                // Etapa de merge distribuído: recebe um segundo vetor já ordenado (vindo de
                // outro servidor)
                // e usa a ThreadJuntadora para intercalar esse vetor novo com o que já estava
                // guardado aqui na memória.
                else if (comunicado instanceof PedidoDeMerge) {
                    PedidoDeMerge pedido = (PedidoDeMerge) comunicado;
                    byte[] segundoVetor = pedido.getVetor();

                    System.out.println("[Merge] Recebido 2o vetor de " + segundoVetor.length + " elementos.");

                    long inicio = System.currentTimeMillis();
                    ThreadJuntadora juntadora = new ThreadJuntadora(this.vetorEmMemoria, segundoVetor);
                    juntadora.start();
                    juntadora.join();
                    this.vetorEmMemoria = juntadora.getResultado();
                    long tempoGasto = System.currentTimeMillis() - inicio;

                    System.out.println("[Merge] Concluido em " + tempoGasto + " ms. Novo tamanho em memoria: "
                            + this.vetorEmMemoria.length);
                    this.usuario.receba(new MergePronto());
                }

                // Entrega final: quando o cliente solicita o vetor pronto, empacotamos o
                // vetorEmMemoria
                // dentro de um Resultado, enviamos pela rede e zeramos a referência local para
                // liberar memória.
                else if (comunicado instanceof PedidoDeResultado) {
                    System.out.println("[Resultado] Enviando vetor final de " + this.vetorEmMemoria.length
                            + " elementos ao cliente.");
                    this.usuario.receba(new Resultado(this.vetorEmMemoria));
                    this.vetorEmMemoria = null;
                }

                else if (comunicado instanceof PedidoParaSair) {
                    synchronized (this.usuarios) {
                        this.usuarios.remove(this.usuario);
                    }
                    // Limpa a memória caso o cliente encerre a conexão antes de pedir o resultado
                    this.vetorEmMemoria = null;
                    this.usuario.adeus();
                    return;
                }
            }
        } catch (Exception erro) {
            try {
                transmissor.close();
                receptor.close();
            } catch (Exception falha) {
            } // so tentando fechar antes de acabar a thread

            return;
        }
    }

    // Reaproveita a lógica multithread da 1a atividade: descobre quantos núcleos a
    // CPU tem,
    // divide o vetor em fatias menores para as threads Ordenadora ordenarem ao
    // mesmo tempo
    // e depois vai juntando os pares ordenados usando a ThreadJuntadora até sobrar
    // um vetor único.
    private byte[] ordenarParalelo(byte[] vetor) throws Exception {
        int tamanho = vetor.length;
        if (tamanho <= 1)
            return vetor;

        // Reserva 1 núcleo livre para o sistema operacional não travar durante a
        // ordenação
        int n = Runtime.getRuntime().availableProcessors() - 1;
        if (n < 1)
            n = 1;
        if (tamanho < n)
            n = tamanho;

        // Fatiamento do vetor recebido em 'n' subvetores de tamanhos quase iguais
        Vector<byte[]> vetorDivs = new Vector<>();
        int tamanhoDivs = tamanho / n;
        int resto = tamanho % n;
        int inicio = 0;

        for (int i = 0; i < n; i++) {
            int qntEls = tamanhoDivs + (resto > 0 ? 1 : 0);
            resto--;

            byte[] divs = new byte[qntEls];
            for (int j = 0; j < qntEls; j++) {
                divs[j] = vetor[inicio + j];
            }

            vetorDivs.add(divs);
            inicio += qntEls;
        }

        // Dispara todas as threads Ordenadora em paralelo e aguarda todas terminarem
        // com join()
        Vector<Ordenadora> ordenadoras = new Vector<>();
        for (int i = 0; i < vetorDivs.size(); i++) {
            ordenadoras.add(new Ordenadora(vetorDivs.get(i)));
            ordenadoras.get(i).start();
        }

        vetorDivs.clear();
        for (int i = 0; i < n; i++) {
            ordenadoras.get(i).join();
            vetorDivs.add(ordenadoras.get(i).getResultado());
        }

        // Intercalação em árvore: junta os subvetores ordenados de dois em dois até
        // restar apenas 1 vetor final
        Vector<ThreadJuntadora> juntadoras = new Vector<>();
        Vector<byte[]> vetorResto = new Vector<>();

        while (vetorDivs.size() > 1) {
            int qntJuntadoras = vetorDivs.size() / 2;
            juntadoras.clear();

            for (int i = 0; i < qntJuntadoras; i++) {
                juntadoras.add(new ThreadJuntadora(vetorDivs.get(i * 2), vetorDivs.get(i * 2 + 1)));
                juntadoras.get(i).start();
            }

            // Se sobrar um subvetor ímpar na rodada, guarda ele para entrar na próxima
            // rodada de merge
            if (vetorDivs.size() % 2 != 0) {
                vetorResto.add(vetorDivs.get(vetorDivs.size() - 1));
            }

            vetorDivs.clear();
            vetorDivs.addAll(vetorResto);
            vetorResto.clear();

            for (int i = 0; i < qntJuntadoras; i++) {
                juntadoras.get(i).join();
                vetorDivs.add(juntadoras.get(i).getResultado());
            }
        }

        return vetorDivs.get(0);
    }
}