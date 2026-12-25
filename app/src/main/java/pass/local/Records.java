package pass.local;
import org.json.*;
import java.util.*;

class Records {
    static boolean linked(JSONObject r,String pkg,String sig,String site){
        if(r.optBoolean("deleted"))return false;
        if(!site.isEmpty())return Arrays.asList(r.optString("sites").split(" ")).contains(site);
        return (pkg.equals(r.optString("pkg"))&&sig.equals(r.optString("sig")))||
            Arrays.asList(r.optString("extra").split(" ")).contains(pkg+"|"+sig);
    }
    static JSONObject update(JSONObject old,JSONObject row)throws Exception{
        long now=System.currentTimeMillis();
        row.remove("history");
        if(!old.optString("pass").equals(row.optString("pass")))row.put("changed",now);
        return row.put("modified",now).put("created",old.optLong("created",now))
            .put("id",old.optString("id",UUID.randomUUID().toString()));
    }
    static String identity(JSONObject r){
        return new JSONArray().put(r.optString("name")).put(r.optString("user")).put(r.optString("pkg")).put(r.optString("sites")).toString();
    }
}
