package app.dayline.calendar;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** A provider can return a vCard per linked account for one Android contact. */
final class ContactCard {
    static byte[] compress(InputStream stream) throws IOException {
        BufferedReader in=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8));
        Set<String> fields=new LinkedHashSet<>(), singles=new HashSet<>();
        StringBuilder field=new StringBuilder();
        String line;
        int starts=0, ends=0;
        boolean quotedPrintable=false, base64=false;
        while((line=in.readLine())!=null){
            boolean newProperty=line.indexOf(':')>0 && !line.startsWith(" ") && !line.startsWith("\t");
            boolean continuation=field.length()>0 && (line.startsWith(" ")||line.startsWith("\t")||
                    (quotedPrintable && field.charAt(field.length()-1)=='=')||(base64 && !line.isEmpty() && !newProperty));
            if(continuation){field.append("\r\n").append(line);continue;}
            add(fields,singles,field.toString());
            field.setLength(0);quotedPrintable=false;base64=false;
            if(line.equalsIgnoreCase("BEGIN:VCARD")){starts++;continue;}
            if(line.equalsIgnoreCase("END:VCARD")){ends++;continue;}
            if(line.isEmpty())continue;
            field.append(line);
            String header=line.substring(0,Math.max(0,line.indexOf(':'))).toUpperCase(Locale.ROOT);
            quotedPrintable=header.contains("ENCODING=QUOTED-PRINTABLE");
            base64=header.contains("ENCODING=BASE64")||header.contains("ENCODING=B");
        }
        add(fields,singles,field.toString());
        if(starts==0||starts!=ends||fields.isEmpty())throw new IOException("Incomplete contact card");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(Writer out=new OutputStreamWriter(new GZIPOutputStream(bytes),StandardCharsets.UTF_8)){
            out.write("BEGIN:VCARD\r\n");
            for(String value:fields){out.write(value);out.write("\r\n");}
            out.write("END:VCARD\r\n");
        }
        return bytes.toByteArray();
    }
    private static void add(Set<String> fields,Set<String> singles,String field){
        if(field.isEmpty())return;
        String name=field.split("[;:]",2)[0].toUpperCase(Locale.ROOT);
        switch(name){
            case "VERSION":case "N":case "FN":case "UID":case "REV":case "PHOTO":case "PRODID":
                if(!singles.add(name))return;
        }
        fields.add(field);
    }
}
