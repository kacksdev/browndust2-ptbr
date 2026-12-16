using BD2PTBR;
using TMPro;
int assertions=0;
void Expect(bool condition,string label){if(!condition)throw new Exception(label);assertions++;}
TMP_Text Label(string value,float width=120,float height=46,bool wrap=false)=>new(){text=value,fontSize=20,rectTransform=new(){rect=new(){width=width,height=height}},enableWordWrapping=wrap};
var label=Label("Coleta diária");int recursiveCallbacks=0;
label.Assigned=t=>{if(++recursiveCallbacks>3)throw new Exception("setter recursion");CompactMenuLabelLayout.EnsureFor(t);};
CompactMenuLabelLayout.EnsureFor(label);Expect(label.enableWordWrapping && label.text=="Coleta\ndiária","compact label explicitly breaks within native slot");
Expect(recursiveCallbacks==1,"postfix reentry bounded");
CompactMenuLabelLayout.EnsureFor(label);Expect(recursiveCallbacks==1,"idempotent render");
label.text="Outro controle";Expect(!label.enableWordWrapping && label.text=="Outro controle","pooled component restored without replacing new text");
var title=Label("Coleta diária",500);CompactMenuLabelLayout.EnsureFor(title);Expect(!title.enableWordWrapping && title.text=="Coleta diária","wide page title unchanged");
var other=Label("Outro controle");CompactMenuLabelLayout.EnsureFor(other);Expect(!other.enableWordWrapping && other.text=="Outro controle","other narrow controls unchanged");
var tooShort=Label("Coleta diária",120,20);CompactMenuLabelLayout.EnsureFor(tooShort);Expect(!tooShort.enableWordWrapping && tooShort.text=="Coleta diária","one-line slot excluded");
var already=Label("Coleta diária",120,46,true);CompactMenuLabelLayout.EnsureFor(already);Expect(already.text=="Coleta\ndiária","native wrap also receives explicit break");already.text="Outro controle";CompactMenuLabelLayout.EnsureFor(already);Expect(already.enableWordWrapping,"native wrapping preserved");
var resized=Label("Coleta diária");CompactMenuLabelLayout.EnsureFor(resized);resized.rectTransform.rect=new(){width=500,height=46};CompactMenuLabelLayout.EnsureFor(resized);Expect(!resized.enableWordWrapping && resized.text=="Coleta diária","wide layout restores one-line label");
var retyped=Label("Coleta diária");CompactMenuLabelLayout.EnsureFor(retyped);retyped.text="Coleta diária";CompactMenuLabelLayout.EnsureFor(retyped);Expect(retyped.text=="Coleta\ndiária","native text refresh keeps compact formatting");
Expect(label.fontSize==20 && label.rectTransform.rect.width==120 && label.rectTransform.rect.height==46,"font and rectangle preserved");
CompactMenuLabelLayout.EnsureFor(null);
Console.WriteLine(System.Text.Json.JsonSerializer.Serialize(new{passed=true,assertions,coverage="actual 120x46/font20 slot; explicit break; native wrap; setter reentry; pooling; title; controls; resize; geometry preservation"}));
namespace TMPro { public class TMP_Text {private string value;public string text{get=>value;set{this.value=value;Assigned?.Invoke(this);}}public Action<TMP_Text> Assigned{get;set;} public float fontSize{get;set;} public bool enableWordWrapping{get;set;} public RectTransform rectTransform{get;set;} } public class RectTransform{public Rect rect{get;set;}} public struct Rect {public float width,height;} }
