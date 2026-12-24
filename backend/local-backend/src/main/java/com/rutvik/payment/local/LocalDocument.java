package com.rutvik.payment.local;
 
 import java.math.BigDecimal;
 import java.nio.charset.StandardCharsets;
 import java.util.*;
 
 final class LocalDocument {
   private LocalDocument(){}
   // Only internal ASCII titles, UUIDs, enum values and decimal amounts enter the content stream.
   static byte[] render(String title, UUID id, String status, BigDecimal amount){
     String content="BT /F1 24 Tf 60 760 Td ("+title+") Tj /F1 12 Tf 0 -42 Td (Reference  "+id+") Tj 0 -28 Td (Status  "+status+") Tj 0 -28 Td (INR "+amount.toPlainString()+") Tj 0 -64 Td (Synthetic demonstration only) Tj ET\n";
     List<String> objects=List.of("<< /Type /Catalog /Pages 2 0 R >>",
       "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
       "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
       "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
       "<< /Length "+content.length()+" >>\nstream\n"+content+"endstream");
     StringBuilder pdf=new StringBuilder("%PDF-1.4\n");
     StringBuilder offsets=new StringBuilder("xref\n0 6\n0000000000 65535 f \n");
     int i=1;
     for(String object:objects){
       offsets.append(String.format(Locale.ROOT,"%010d 00000 n \n",pdf.length()));
       pdf.append(i++).append(" 0 obj\n").append(object).append("\nendobj\n");
     }
     int start=pdf.length();
     return pdf.append(offsets).append("trailer\n<< /Root 1 0 R /Size 6 >>\nstartxref\n").append(start).append("\n%%EOF\n").toString().getBytes(StandardCharsets.US_ASCII);
   }
 }
 