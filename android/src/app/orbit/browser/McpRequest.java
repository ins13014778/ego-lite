package app.orbit.browser;

import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import android.os.Bundle;
import static app.orbit.browser.App.*;

/** Stateless Streamable HTTP. One bounded POST per connection, JSON responses only. */
final class McpRequest {
    static final Set<String> VERSIONS=new HashSet<>(Arrays.asList("2025-11-25","2025-06-18","2025-03-26"));
    static final LinkedHashMap<String,String[]> TOOLS=new LinkedHashMap<>();
    static void tool(String name,String help,String... args){TOOLS.put(name,new String[]{help,String.join(" ",args)});}
    static {
        tool("status","Get the selected space's state, label and active tab. Spaces are 1, 2 and 3.");
        tool("tabs","List tabs, IDs and ownership in a space.");
        tool("info","Describe a tab.");
        tool("new_tab","Open an HTTPS URL in a new agent-owned tab. Defaults to background.","url","focus");
        tool("activate","Display this tab in the workspace.","tab!");
        tool("close","Close one agent-owned tab.","tab!");
        tool("finish","Close all agent-owned tabs in this space. Keep user tabs.");
        tool("handoff","Pause agent access for this space. Only the phone user can resume.");
        tool("events","List recent action names, excluding form data.");
        tool("navigate","Navigate a tab to an HTTPS URL.","url!");
        tool("back","Go back one page.");
        tool("forward","Go forward one page.");
        tool("reload","Reload this page.");
        tool("snapshot","Read page text and interactive elements with transient refs. Refresh after navigation.","limit","offset");
        tool("text","Read a bounded page text slice.","limit","offset");
        tool("screenshot","Capture the tab viewport as JPEG. Requires phone approval on external sites.");
        tool("click","Click a visible element by ref, exact text=, xpath= or CSS.","target!");
        tool("double_click","Double-click a visible element.","target!");
        tool("hover","Dispatch hover events to an element.","target!");
        tool("focus","Focus an element.","target!");
        tool("fill","Replace ordinary input text. Private fields require manual entry.","target!","value!");
        tool("type","Append ordinary input text.","target!","value!");
        tool("select","Select a native option by label or value.","target!","value!");
        tool("press","Send a synthetic Enter, Escape, Tab, Backspace, space or arrow key.","target!","key!");
        tool("tap","Click the element at CSS viewport coordinates.","x!","y!");
        tool("drag","Dispatch HTML drag events between two targets.","target!","to!");
        tool("scroll","Scroll the page or an element by CSS pixels.","dy!","dx","target");
        tool("wait","Wait for loading to end, optionally for text or an element. Timeout in ms, up to 20000.","text","target","timeout");
    }
    static JSONArray schema(){
        JSONArray out=new JSONArray();
        for(String k:TOOLS.keySet()){
            String[] spec=TOOLS.get(k);
            JSONObject props=obj("space",obj("type","integer","minimum",1,"maximum",3,"default",1));
            JSONArray required=new JSONArray();
            String list=(" status tabs events handoff finish new_tab ".contains(" "+k+" ")||spec[1].contains("tab!"))?spec[1]:"tab "+spec[1];
            try{
                for(String arg:list.trim().split(" ")){
                    if(arg.isEmpty())continue;
                    String name=arg.replace("!","");
                    if(arg.endsWith("!"))required.put(name);
                    String type=(" tab offset limit timeout dx dy x y ".contains(" "+name+" "))?"integer":name.equals("focus")?"boolean":"string";
                    props.put(name,obj("type",type));
                }
            }catch(Exception e){throw new IllegalStateException(e);}
            out.put(obj("name",k,"description",spec[0],"inputSchema",obj("type","object","properties",props,"required",required,"additionalProperties",false)));
        }
        return out;
    }
    static JSONObject error(Object id,int code,String msg){return obj("jsonrpc","2.0","id",id,"error",obj("code",code,"message",msg));}
    static JSONObject respond(JSONObject req){
        Object id=req.opt("id");if(id==null)id=JSONObject.NULL;
        String method=req.optString("method","");
        if(!"2.0".equals(req.optString("jsonrpc"))||method.isEmpty()||(!(id instanceof String)&&!(id instanceof Number)&&id!=JSONObject.NULL))
            return error(id,-32600,"Invalid Request");
        if(!req.has("id"))return null;
        JSONObject p=req.optJSONObject("params");if(p==null)p=new JSONObject();
        JSONObject result;
        switch(method){
            case "initialize":
                String version=p.optString("protocolVersion");
                result=obj("protocolVersion",VERSIONS.contains(version)?version:"2025-11-25","capabilities",obj("tools",obj("listChanged",false)),
                    "serverInfo",obj("name","orbit-android","version","0.1.0"),
                    "instructions","Choose space 1, 2 or 3. Prefer new_tab and pass its tab ID. Use wait then snapshot. Only the phone user can resume control.");
                break;
            case "ping":result=obj();break;
            case "tools/list":result=obj("tools",schema());break;
            case "tools/call":
                String name=p.optString("name","");
                JSONObject a=p.optJSONObject("arguments");if(a==null)a=obj();
                if(!TOOLS.containsKey(name))return error(id,-32602,"Unknown tool");
                if(p.has("arguments")&&p.optJSONObject("arguments")==null)return error(id,-32602,"Expected an arguments object");
                try{
                    JSONArray schemas=schema();
                    JSONObject spec=schemas.getJSONObject(new ArrayList<>(TOOLS.keySet()).indexOf(name)).getJSONObject("inputSchema");
                    JSONObject props=spec.getJSONObject("properties");
                    JSONArray required=spec.getJSONArray("required");
                    for(int i=0;i<required.length();i++)if(!a.has(required.getString(i)))return error(id,-32602,"Missing argument: "+required.getString(i));
                    for(Iterator<String> it=a.keys();it.hasNext();){
                        String k=it.next();Object v=a.get(k);
                        if(!props.has(k))return error(id,-32602,"Unknown argument");
                        String type=props.getJSONObject(k).getString("type");
                        boolean ok=type.equals("integer")?v instanceof Integer:type.equals("boolean")?v instanceof Boolean:v instanceof String;
                        if(!ok)return error(id,-32602,"Invalid argument type");
                    }
                }catch(JSONException e){return error(id,-32602,"Invalid parameters");}
                McpService.calls.incrementAndGet();
                JSONObject response=Router.route(name,a);
                JSONObject content="screenshot".equals(name)&&response.has("data")?
                    obj("type","image","data",response.optString("data"),"mimeType","image/jpeg"):obj("type","text","text",response.toString());
                result=obj("content",new JSONArray().put(content),"isError",response.has("error"));
                break;
            default:return error(id,-32601,"Method not found");
        }
        return obj("jsonrpc","2.0","id",id,"result",result);
    }
    private static String line(InputStream in)throws IOException{
        StringBuilder b=new StringBuilder();
        for(;;){
            int x=in.read();if(x<0||b.length()>4096)throw new IOException();
            if(x=='\r'){if(in.read()!='\n')throw new IOException();return b.toString();}
            if(x<32||x>126)throw new IOException();
            b.append((char)x);
        }
    }
    static void handle(Socket client,int port)throws IOException{
        InputStream in=new BufferedInputStream(client.getInputStream());
        OutputStream out=client.getOutputStream();
        String[] first=line(in).split(" ");
        if(first.length!=3||!"/mcp".equals(first[1])){send(out,404,null);return;}
        Map<String,String> h=new HashMap<>();
        for(int size=0;;){
            String l=line(in);if(l.isEmpty())break;
            int i=l.indexOf(':');size+=l.length();
            if(i<1||size>16384||h.put(l.substring(0,i).trim().toLowerCase(Locale.ROOT),l.substring(i+1).trim())!=null){send(out,400,null);return;}
        }
        String host=h.get("host");
        if(!("127.0.0.1:"+port).equals(host)&&!("localhost:"+port).equals(host)){send(out,403,null);return;}
        if(h.containsKey("origin")||h.containsKey("transfer-encoding")){send(out,403,null);return;}
        Bundle config=Router.control("get",0);
        String expected="Bearer "+config.getString("token");
        if(!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),h.getOrDefault("authorization","").getBytes(StandardCharsets.UTF_8))){send(out,401,null);return;}
        if(!first[0].equals("POST")){send(out,405,null);return;}
        if(!h.getOrDefault("content-type","").split(";")[0].trim().equalsIgnoreCase("application/json")){send(out,415,null);return;}
        if(h.containsKey("mcp-protocol-version")&&!VERSIONS.contains(h.get("mcp-protocol-version"))){send(out,400,null);return;}
        int n;try{n=Integer.parseInt(h.getOrDefault("content-length","0"));}catch(NumberFormatException e){n=0;}
        if(n<=0||n>32768){send(out,413,null);return;}
        byte[] body=new byte[n];new DataInputStream(in).readFully(body);
        try{
            JSONObject req=new JSONObject(new String(body,StandardCharsets.UTF_8));
            if(!McpService.live||!expected.equals("Bearer "+Router.control("get",0).getString("token"))){send(out,401,null);return;}
            JSONObject res=respond(req);send(out,res==null?202:200,res);
        }catch(JSONException|StackOverflowError e){send(out,400,error(JSONObject.NULL,-32700,"Parse error"));}
    }
    static void send(OutputStream out,int status,JSONObject value)throws IOException{
        byte[] b=value==null?new byte[0]:value.toString().getBytes(StandardCharsets.UTF_8);
        String reason=status==200?"OK":status==202?"Accepted":status==405?"Method Not Allowed":status==401?"Unauthorized":"Error";
        String headers="HTTP/1.1 "+status+" "+reason+"\r\nContent-Type: application/json\r\nContent-Length: "+b.length+
            "\r\nConnection: close\r\nCache-Control: no-store\r\n"+(status==405?"Allow: POST\r\n":"")+(status==401?"WWW-Authenticate: Bearer\r\n":"")+"\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));out.write(b);out.flush();
    }
}
