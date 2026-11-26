import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;

public class ConversaComTrabalhador extends Thread {
    public enum Tarefa {
        CALIBRAR,
        ORDENAR,
        MERGE_E_DISPENSAR_DOADOR,
        COLETAR_RESULTADO_E_SAIR,
        SAIR
    }

    private final String host;
    private final int porta;
    private Parceiro trabalhador;

    private double peso;
    private Tarefa tarefaAtual;
    private byte[] vetorEntrada;
    private byte[] vetorSaida;
    private ConversaComTrabalhador parceiroDoador;

    private long tempoServidorMs;
    private long tempoRedeETarefaMs;
    private boolean deuCerto;

    public ConversaComTrabalhador(String host, int porta, double pesoInicial) throws Exception {
        if (host == null || host.isEmpty())
            throw new Exception("Host ausente");

        this.host = host;
        this.porta = porta;
        this.peso = pesoInicial;
    }

    public void conectar() throws Exception {
        Socket conexao = new Socket(this.host, this.porta);
        ObjectOutputStream transmissor = new ObjectOutputStream(conexao.getOutputStream());
        transmissor.flush();
        ObjectInputStream receptor = new ObjectInputStream(conexao.getInputStream());

        this.trabalhador = new Parceiro(conexao, receptor, transmissor);
    }

    public Thread prepararCalibragem(byte[] vetorTeste) {
        this.tarefaAtual = Tarefa.CALIBRAR;
        this.vetorEntrada = vetorTeste;
        this.deuCerto = false;
        return new Thread(this);
    }

    public Thread prepararOrdenacao(byte[] fatia) {
        this.tarefaAtual = Tarefa.ORDENAR;
        this.vetorEntrada = fatia;
        this.deuCerto = false;
        return new Thread(this);
    }

    /**
     * Pede o vetor ordenado do servidor 'doador', encerra o 'doador' com
     * PedidoParaSair
     * e envia esse bloco para este servidor ('receptor') executar PedidoDeMerge.
     */
    public Thread prepararMergeComDoador(ConversaComTrabalhador doador) {
        this.tarefaAtual = Tarefa.MERGE_E_DISPENSAR_DOADOR;
        this.parceiroDoador = doador;
        this.deuCerto = false;
        return new Thread(this);
    }

    public Thread prepararColetaFinal() {
        this.tarefaAtual = Tarefa.COLETAR_RESULTADO_E_SAIR;
        this.vetorSaida = null;
        this.deuCerto = false;
        return new Thread(this);
    }

    public Thread prepararSaida() {
        this.tarefaAtual = Tarefa.SAIR;
        this.deuCerto = false;
        return new Thread(this);
    }

    @Override
    public void run() {
        long inicio = System.currentTimeMillis();
        try {
            switch (this.tarefaAtual) {
                case CALIBRAR: {
                    this.trabalhador.receba(new PedidoDeCalibragem(this.vetorEntrada));
                    Comunicado resp = this.trabalhador.envie();

                    if (resp instanceof TempoLevado) {
                        this.tempoServidorMs = ((TempoLevado) resp).getTempo();
                        this.deuCerto = true;
                    } else if (resp instanceof ComunicadoDeDesligamento) {
                        System.err.println("[AVISO] Servidor " + getEndereco() + " foi desativado.");
                    }
                    this.vetorEntrada = null;
                    break;
                }

                case ORDENAR: {
                    this.trabalhador.receba(new PedidoDeOrdenacao(this.vetorEntrada));
                    this.vetorEntrada = null; // libera a fatia no cliente enquanto o servidor ordena

                    Comunicado resp = this.trabalhador.envie();
                    if (resp instanceof OrdenacaoPronta) {
                        this.deuCerto = true;
                    } else if (resp instanceof ComunicadoDeDesligamento) {
                        System.err.println("[AVISO] Servidor " + getEndereco() + " foi desativado.");
                    }
                    break;
                }

                case MERGE_E_DISPENSAR_DOADOR: {
                    // 1. Busca o bloco já ordenado no servidor doador
                    this.parceiroDoador.trabalhador.receba(new PedidoDeResultado());
                    Comunicado respDoador = this.parceiroDoador.trabalhador.envie();

                    if (!(respDoador instanceof Resultado)) {
                        System.err.println("[ERRO] Resposta inesperada do doador " + this.parceiroDoador.getEndereco());
                        break;
                    }

                    byte[] blocoDoador = ((Resultado) respDoador).getVetorResultante();

                    // 2. Libera o servidor doador imediatamente (ele já cumpriu sua parte)
                    this.parceiroDoador.encerrarConexao();

                    // 3. Envia o bloco ao servidor receptor para intercalar com o vetorEmMemoria
                    // dele
                    this.trabalhador.receba(new PedidoDeMerge(blocoDoador));
                    blocoDoador = null;

                    Comunicado respReceptor = this.trabalhador.envie();
                    if (respReceptor instanceof MergePronto) {
                        this.deuCerto = true;
                    }
                    this.parceiroDoador = null;
                    break;
                }

                case COLETAR_RESULTADO_E_SAIR: {
                    this.trabalhador.receba(new PedidoDeResultado());
                    Comunicado resp = this.trabalhador.envie();

                    if (resp instanceof Resultado) {
                        this.vetorSaida = ((Resultado) resp).getVetorResultante();
                        this.deuCerto = true;
                    }

                    encerrarConexao();
                    break;
                }

                case SAIR: {
                    encerrarConexao();
                    this.deuCerto = true;
                    break;
                }
            }
        } catch (Exception erro) {
            System.err.println(
                    "[ERRO] Falha na tarefa " + this.tarefaAtual + " com " + getEndereco() + ": " + erro.getMessage());
            this.deuCerto = false;
        } finally {
            this.tempoRedeETarefaMs = System.currentTimeMillis() - inicio;
        }
    }

    public void encerrarConexao() {
        if (this.trabalhador != null) {
            try {
                this.trabalhador.receba(new PedidoParaSair());
                this.trabalhador.adeus();
            } catch (Exception ignored) {
            }
            this.trabalhador = null;
        }
    }

    public String getEndereco() {
        return this.host + ":" + this.porta;
    }

    public double getPeso() {
        return this.peso;
    }

    public void setPeso(double peso) {
        this.peso = peso;
    }

    public byte[] getVetorSaida() {
        return this.vetorSaida;
    }

    public long getTempoServidorMs() {
        return this.tempoServidorMs;
    }

    public long getTempoRedeETarefaMs() {
        return this.tempoRedeETarefaMs;
    }

    public boolean deuCerto() {
        return this.deuCerto;
    }
}