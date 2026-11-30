import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;

public class ConversaComTrabalhador implements Runnable {
    private String host;
    private int porta;
    private Parceiro trabalhador;

    private double peso;
    private int operacao; // 1: calibrar, 2: ordenar, 3: merge, 4: coletar
    private byte[] vetor;
    private ConversaComTrabalhador doador;

    private long tempoServidorMs;
    private long tempoRedeETarefaMs;
    private boolean deuCerto;

    public ConversaComTrabalhador(String host, int porta, double peso) throws Exception {
        if (host == null || host.isEmpty())
            throw new Exception("Host ausente");

        this.host = host;
        this.porta = porta;
        this.peso = peso;
    }

    public void conectar() throws Exception {
        Socket conexao = new Socket(this.host, this.porta);
        ObjectOutputStream transmissor = new ObjectOutputStream(conexao.getOutputStream());
        transmissor.flush();
        ObjectInputStream receptor = new ObjectInputStream(conexao.getInputStream());

        this.trabalhador = new Parceiro(conexao, receptor, transmissor);
    }

    private Thread preparar(int operacao, byte[] vetor, ConversaComTrabalhador doador) {
        this.operacao = operacao;
        this.vetor = vetor;
        this.doador = doador;
        this.deuCerto = false;
        return new Thread(this);
    }

    public Thread prepararCalibragem(byte[] vetorTeste) {
        return preparar(1, vetorTeste, null);
    }

    public Thread prepararOrdenacao(byte[] fatia) {
        return preparar(2, fatia, null);
    }

    public Thread prepararMergeComDoador(ConversaComTrabalhador doador) {
        return preparar(3, null, doador);
    }

    public Thread prepararColetaFinal() {
        return preparar(4, null, null);
    }

    public void run() {
        long inicio = System.currentTimeMillis();
        try {
            if (this.operacao == 1) // Calibrar
            {
                this.trabalhador.receba(new PedidoDeCalibragem(this.vetor));
                this.vetor = null;

                Comunicado resp = this.trabalhador.envie();
                if (resp instanceof TempoLevado) {
                    this.tempoServidorMs = ((TempoLevado) resp).getTempo();
                    this.deuCerto = true;
                }
            } else if (this.operacao == 2) // Ordenar
            {
                this.trabalhador.receba(new PedidoDeOrdenacao(this.vetor));
                this.vetor = null;

                if (this.trabalhador.envie() instanceof OrdenacaoPronta)
                    this.deuCerto = true;
            } else if (this.operacao == 3) // Merge com doador
            {
                this.doador.trabalhador.receba(new PedidoDeResultado());
                Comunicado respDoador = this.doador.trabalhador.envie();

                if (respDoador instanceof Resultado) {
                    byte[] blocoDoador = ((Resultado) respDoador).getVetorResultante();
                    this.doador.encerrarConexao();

                    this.trabalhador.receba(new PedidoDeMerge(blocoDoador));
                    if (this.trabalhador.envie() instanceof MergePronto)
                        this.deuCerto = true;
                }
                this.doador = null;
            } else if (this.operacao == 4) // Coletar resultado final
            {
                this.trabalhador.receba(new PedidoDeResultado());
                Comunicado resp = this.trabalhador.envie();

                if (resp instanceof Resultado) {
                    this.vetor = ((Resultado) resp).getVetorResultante();
                    this.deuCerto = true;
                }
                encerrarConexao();
            }
        } catch (Exception erro) {
            System.err.println("Falha com " + getEndereco() + ": " + erro.getMessage());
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
            } catch (Exception erro) {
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
        return this.vetor;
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