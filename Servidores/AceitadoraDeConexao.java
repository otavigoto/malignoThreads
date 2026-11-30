package Servidores;
import java.net.*;
import java.util.*;

public class AceitadoraDeConexao extends Thread
{
    private ServerSocket pedido;
    private ArrayList<Parceiro> usuarios;

    public AceitadoraDeConexao
    (String porta, ArrayList<Parceiro> usuarios)
    throws Exception
    {
        if (porta==null)
            throw new Exception ("Porta ausente");

        try
        {
            this.pedido =
            new ServerSocket (Integer.parseInt(porta));
        }

        catch (Exception  erro)
        {
            throw new Exception ("Porta invalida");
        }

        if (usuarios==null)
            throw new Exception ("Usuarios ausentes");

        this.usuarios = usuarios;
    }

    public void run ()
    {
        for(;;)
        {
            Socket conexao=null;
            try
            {
                conexao = this.pedido.accept();
            }
            catch (Exception erro)
            {
                if (this.pedido.isClosed()) return; //para encerrar de forma limpa quando o servidor for desativado
                continue;
            }

            SupervisoraDeConexao supervisoraDeConexao=null;
            try
            {
                supervisoraDeConexao =
                new SupervisoraDeConexao (conexao, usuarios);
            }
            catch (Exception erro)
            {} // sei que passei parametros corretos para o construtor

            System.out.println("Cliente conectado: " + conexao.getInetAddress().getHostAddress());
            supervisoraDeConexao.start();
            try
            {
                supervisoraDeConexao.join();
            }
            catch (InterruptedException erro)
            {} //pra atender so um cliente por vez

        }
    }

    public void fechar()
    {
        try
        {
            this.pedido.close();
        }
        catch (Exception erro)
        {}
    }
}
