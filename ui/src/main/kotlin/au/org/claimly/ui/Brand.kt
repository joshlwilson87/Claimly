package au.org.claimly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.*

private val Light = lightColorScheme(primary=Color(0xFFAD391C),onPrimary=Color.White,background=Color(0xFFF8F0E5),surface=Color(0xFFFFF8EE),onBackground=Color(0xFF381C12),onSurface=Color(0xFF381C12),onSurfaceVariant=Color(0xFF381C12),outline=Color(0xFFD8C7B7),surfaceVariant=Color(0xFFF0E3D5),secondaryContainer=Color(0xFFF0D8C7),onSecondaryContainer=Color(0xFF381C12))
private val Dark = darkColorScheme(primary=Color(0xFFE77B5B),onPrimary=Color(0xFF30251F),background=Color(0xFF30251F),surface=Color(0xFF42352C),onBackground=Color(0xFFF8F0E5),onSurface=Color(0xFFF8F0E5),onSurfaceVariant=Color(0xFFF8F0E5),outline=Color(0xFF66564A),surfaceVariant=Color(0xFF42352C),secondaryContainer=Color(0xFF66564A),onSecondaryContainer=Color(0xFFF8F0E5))
@Composable fun ClaimlyTheme(content:@Composable ()->Unit) {
    MaterialTheme(colorScheme=if(isSystemInDarkTheme()) Dark else Light,shapes=Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(16.dp)),content=content)
}
@Composable internal fun ClaimlyBrandHeader() {
    val context=LocalContext.current
    val name=if(isSystemInDarkTheme()) "claimly_wordmark_dark" else "claimly_wordmark_light"
    // Resource lookup allows the lead to merge this source into any Android namespace.
    val resource=context.resources.getIdentifier(name,"drawable",context.packageName)
    if(resource!=0) Image(painterResource(resource),contentDescription="Claimly — Expense claims made simple",modifier=Modifier.width(240.dp).height(76.dp))
    else Text("Claimly",style=MaterialTheme.typography.headlineLarge)
}
@Composable internal fun ClaimlyNavIcon(name:String) {
    val color=LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val w=size.width; val h=size.height; val stroke=1.7.dp.toPx()
        fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(color,Offset(w*x,h*y),Offset(w*a,h*b),stroke)
        when(name){
            "Home"->{line(.1f,.45f,.5f,.12f);line(.5f,.12f,.9f,.45f);line(.22f,.36f,.22f,.88f);line(.78f,.36f,.78f,.88f);line(.22f,.88f,.78f,.88f);line(.43f,.88f,.43f,.62f);line(.57f,.88f,.57f,.62f)}
            "Claims"->{for(y in listOf(.12f,.36f,.60f)){line(.12f,y+.14f,.5f,y);line(.5f,y,.88f,y+.14f);line(.88f,y+.14f,.5f,y+.28f);line(.5f,y+.28f,.12f,y+.14f)}}
            "Invoices"->{drawRect(color,Offset(w*.22f,h*.1f),Size(w*.56f,h*.8f),style=Stroke(stroke));for(y in listOf(.35f,.5f,.65f))line(.33f,y,.67f,y)}
            else->{drawCircle(color,w*.35f,style=Stroke(stroke));drawCircle(color,w*.12f,style=Stroke(stroke));for(i in 0..7){val a=i*Math.PI/4;line((.5+.35*kotlin.math.cos(a)).toFloat(),(.5+.35*kotlin.math.sin(a)).toFloat(),(.5+.46*kotlin.math.cos(a)).toFloat(),(.5+.46*kotlin.math.sin(a)).toFloat())}}
        }
    }
}
@Composable internal fun ClaimlyDashboard(invoices:List<Invoice>,batches:List<Batch>,busy:Boolean,onImport:()->Unit,onKind:(BatchKind)->Unit,onClaims:()->Unit){
    Text("Dashboard",style=MaterialTheme.typography.headlineSmall)
    Button(onClick=onImport,enabled=!busy,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth().heightIn(min=64.dp)) { Text("Add receipt",style=MaterialTheme.typography.titleMedium); Spacer(Modifier.weight(1f)); Text("›") }
    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        BatchKind.values().forEach { kind ->
            val expenses=batches.filter{it.kind==kind && it.state==BatchState.DRAFT}.flatMap{it.expenses}
            Card(onClick={onKind(kind)},modifier=Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    ClaimlyNavIcon("Claims")
                    Text(if(kind==BatchKind.MDBA) "MDBA Claim" else "Reimbursement",style=MaterialTheme.typography.titleSmall)
                    Text("${expenses.size} items",style=MaterialTheme.typography.bodySmall)
                    Text(money(expenses.sumOf{it.grossCents}),style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    Text("Your claim activity",style=MaterialTheme.typography.titleMedium)
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
            listOf(invoices.size.toString() to "Receipts",batches.count{it.state==BatchState.DRAFT}.toString() to "Drafts",batches.count{it.state==BatchState.PAID}.toString() to "Paid").forEach{(value,label)->Column(horizontalAlignment=Alignment.CenterHorizontally){Text(value,style=MaterialTheme.typography.titleLarge);Text(label,style=MaterialTheme.typography.labelMedium)}}
        }
    }
    OutlinedButton(onClick=onClaims,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("View all claims")}
}
