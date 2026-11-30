package Servidores;

import java.util.*;

public class Servidor
{
    public static final String PORTA_PADRAO = "3000";

    public static void main(String[] args)
    {
        if (args.length > 1)
        {
            System.err.println("Uso esperado: java Servidores.Servidor [PORTA]\n");
            return;
        }

        String porta = Servidor.PORTA_PADRAO;
        if (args.length == 1)
            porta = args[0];

        ArrayList<Parceiro> usuarios = new ArrayList<>();

        AceitadoraDeConexao aceitadoraDeConexao = null;
        try
        {
            aceitadoraDeConexao = new AceitadoraDeConexao(porta, usuarios);
            aceitadoraDeConexao.start();
        }
        catch (Exception erro)
        {
            System.err.println("Escolha uma porta apropriada e liberada para uso!\n");
            return;
        }

        System.out.println("Servidor rodando na porta " + porta + "...");

        for (;;)
        {
            System.out.println("O servidor esta ativo! Para desativa-lo, use o comando \"DESATIVAR\"\n");
            System.out.print("> ");

            String comando = null;
            try
            {
                comando = Teclado.getUmString();
            }
            catch (Exception erro)
            {}

            if (comando != null && comando.equalsIgnoreCase("DESATIVAR"))
            {
                synchronized (usuarios)
                {
                    ComunicadoDeDesligamento comunicadoDeDesligamento = new ComunicadoDeDesligamento();

                    for (Parceiro usuario : usuarios)
                    {
                        try
                        {
                            usuario.receba(comunicadoDeDesligamento);
                            usuario.adeus();
                        }
                        catch (Exception erro)
                        {}
                    }
                }

                aceitadoraDeConexao.fechar();
                System.out.println("O servidor foi desativado!\n");
                System.exit(0);
            }
            else
            {
                System.err.println("Comando invalido!\n");
            }
        }
    }
}