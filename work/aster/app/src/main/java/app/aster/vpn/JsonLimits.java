package app.aster.vpn;

import org.json.*;

/** Bound nesting before Android's recursive JSON parser sees untrusted data. */
final class JsonLimits {
    static void check(String text,int max)throws JSONException{check(text,max,64);}
    static void check(String text,int max,int maxDepth)throws JSONException{
        if(text==null||text.length()>max)throw new JSONException("JSON превышает допустимый размер");int depth=0;char quote=0;boolean escape=false,line=false,block=false,literal=false;
        for(int i=0;i<text.length();i++){char ch=text.charAt(i);if(line){if(ch=='\n'||ch=='\r')line=false;continue;}if(block){if(ch=='*'&&i+1<text.length()&&text.charAt(i+1)=='/'){block=false;i++;}continue;}
            if(quote!=0){if(escape)escape=false;else if(ch=='\\')escape=true;else if(ch==quote)quote=0;continue;}
            // Android also accepts unquoted literals/keys containing quote characters.
            // A quote within such a token must not hide subsequent nested containers.
            if(literal){if("{}[]/\\:,=;# \t\f\r\n".indexOf(ch)<0)continue;literal=false;}
            if(ch=='"'||ch=='\''){quote=ch;continue;}if(ch=='#'){line=true;continue;}if(ch=='/'&&i+1<text.length()){char next=text.charAt(i+1);if(next=='/'){line=true;i++;continue;}if(next=='*'){block=true;i++;continue;}}
            if(ch=='{'||ch=='['){if(++depth>maxDepth)throw new JSONException("Слишком сложный JSON: превышена глубина вложенности");}else if(ch=='}'||ch==']'){if(--depth<0)throw new JSONException("Некорректная структура JSON");}else if(":,=; \t\f\r\n".indexOf(ch)<0)literal=true;
        }
    }
    static JSONObject object(String text,int max)throws JSONException{check(text,max);return new JSONObject(text);}
    static JSONObject backup(String text,int max)throws JSONException{check(text,max,96);return new JSONObject(text);}
    static Object stored(String text)throws JSONException{check(text,Integer.MAX_VALUE,96);return new JSONTokener(text).nextValue();}
}
