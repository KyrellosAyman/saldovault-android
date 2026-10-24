import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import com.saldovault.core.FramedBackup;
class InspectSyntheticArchive {
 static byte[] read(byte[] bytes,char[] password)throws Exception {
  try(InputStream in=FramedBackup.INSTANCE.decrypt(new ByteArrayInputStream(bytes),password)){return in.readAllBytes();}
 }
 public static void main(String[] args)throws Exception {
  Path path=Path.of(args[0]);if(Files.size(path)>1048576)throw new IllegalArgumentException("Synthetic fixture size guard");
  byte[] bytes=Files.readAllBytes(path);if(!FramedBackup.INSTANCE.isFormat(bytes))throw new IllegalArgumentException("Expected framed archive");
  char[] password="Owner recovery QA 2026".toCharArray();byte[] plain=read(bytes,password);
  int entries=0,audio=0;boolean data=false,empty=false,manifest=false;
  try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(plain))) {
   for(ZipEntry e;(e=zip.getNextEntry())!=null;) {
    entries++;byte[] content=zip.readAllBytes();
    if(e.getName().equals("data.json"))data=true;
    if(e.getName().startsWith("audio/"))audio++;
    if(e.getName().equals("manifest.json")){manifest=true;empty=new String(content,StandardCharsets.UTF_8).matches("(?s).*\"audio\"\\s*:\\s*\\[\\s*\\].*");}
    Arrays.fill(content,(byte)0);
   }
  }
  Arrays.fill(plain,(byte)0);boolean wrong=false,corrupt=false;
  try {read(bytes,"Wrong recovery QA 2026".toCharArray());}catch(Exception expected){wrong=true;}
  byte[] damaged=bytes.clone();damaged[damaged.length-1]^=1;
  try {read(damaged,password);}catch(Exception expected){corrupt=true;}
  Arrays.fill(password,'\0');Arrays.fill(damaged,(byte)0);Arrays.fill(bytes,(byte)0);
  if(!data||!manifest||!wrong||!corrupt)throw new IllegalStateException("Archive controls failed");
  System.out.println("{\"archive_entries\":"+entries+",\"audio_files\":"+audio+",\"manifest_audio_empty\":"+empty+",\"data_entry_present\":"+data+",\"wrong_secret_rejected\":"+wrong+",\"corruption_rejected\":"+corrupt+"}");
 }
}
