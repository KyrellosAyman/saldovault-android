import java.nio.file.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import maestro.orchestra.*;
import maestro.orchestra.yaml.*;
public final class FlowEnvProbe {
 public static void main(String[] args) throws Exception {
  if (args.length != 3) throw new AssertionError("ASCII paths only");
  for(String a:args) if(!a.chars().allMatch(c->c<128)) throw new AssertionError("nonASCII argv");
  Path generated=Path.of(args[0]), original=Path.of(args[1]);
  Map<?,?> expected=new ObjectMapper().readValue(Path.of(args[2]).toFile(),Map.class);
  YamlConfig config=YamlCommandReader.INSTANCE.readConfig(generated);
  if(!expected.equals(config.getEnv())) throw new AssertionError("Config env differs");
  List<MaestroCommand> commands=YamlCommandReader.INSTANCE.readCommands(generated);
  List<MaestroCommand> old=YamlCommandReader.INSTANCE.readCommands(original);
  List<MaestroCommand> noEnv=new ArrayList<>(); int definitions=0;
  for(MaestroCommand c:commands) {
   if(c.getDefineVariablesCommand()!=null) {
    definitions++; if(!expected.equals(c.getDefineVariablesCommand().getEnv())) throw new AssertionError("Command env differs");
   } else noEnv.add(c);
  }
  if(definitions!=1 || !old.equals(noEnv)) throw new AssertionError("Parsed flow actions changed: "+definitions+"/"+old.size()+"/"+noEnv.size());
  for(var e: config.getEnv().entrySet()) {
   System.out.print(e.getKey()+"="); e.getValue().codePoints().forEach(c->System.out.printf("%04x,",c)); System.out.println();
  }
  System.out.println("UTF8_CONFIG_AND_COMMAND_ENV_EXACT; ORIGINAL_PARSED_ACTIONS_EXACT; DEFINITIONS="+definitions);
 }
}
