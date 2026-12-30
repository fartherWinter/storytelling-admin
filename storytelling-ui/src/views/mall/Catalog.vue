<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { can } from '@/utils/permission'
import { read, write, yuan, type Category, type Page, type Product, type Sku } from '@/api/mall'

const emit = defineEmits<{changed:[]}>()
const editable = computed(()=>can('mall:catalog:edit'))
const products = ref<Product[]>([])
const categories = ref<Category[]>([])
const skus = ref<Sku[]>([])
const selected = ref<Product>()
const selectedIds = ref<number[]>([])
const keyword = ref('')
const categoryId = ref<number>()
const status = ref<number>()
const total = ref(0)
const current = ref(1)
const busy = ref(false)
const saving = ref(false)
const error = ref(false)
const loadingSkus = ref(false)
const skuError = ref(false)
const showCategories = ref(false)
const showSkus = ref(false)
const editor = ref<''|'分类'|'商品'|'规格'|'批量调价'|'批量调整库存'>('')
const fields = ref({id:0,name:'',code:'',unit:'件',price:0,stock:0,categoryId:undefined as number|undefined,
  description:'',status:1,attributes:'',operation:'in'})
const heading = computed(() => editor.value.startsWith('批量') ? editor.value : (fields.value.id?'编辑':'新增')+editor.value)
let revision = 0
async function load(reset=false) {
  if (reset) current.value=1
  busy.value=true
  error.value=false
  const version=++revision
  try {
    const [data,groups] = await Promise.all([
      read<Page<Product>>('products',{current:current.value,size:12,keyword:keyword.value,categoryId:categoryId.value,status:status.value}),
      read<Category[]>('categories')
    ])
    if (version!==revision) return
    categories.value=groups
    products.value=data.records
    total.value=data.total
    if (selected.value) selected.value=products.value.find(p=>p.id===selected.value?.id)??selected.value
  } catch { if(version===revision) error.value=true }
  finally { if(version===revision) busy.value=false }
}
async function listSkus(product:Product) {
  selected.value=product
  selectedIds.value=[]
  skus.value=[]
  showSkus.value=true
  loadingSkus.value=true
  skuError.value=false
  try {
    const rows=await read<Sku[]>(`products/${product.id}/skus`)
    if (selected.value?.id===product.id) skus.value=rows
  } catch { if (selected.value?.id===product.id) skuError.value=true }
  finally { if (selected.value?.id===product.id) loadingSkus.value=false }
}
function open(type:typeof editor.value, row?:Category|Product|Sku) {
  fields.value={id:row?.id??0,code:row?.code??'',name:row?.name??'',status:row?.status??1,operation:'in',
    price:row && 'price' in row?row.price:0,stock:0,attributes:row && 'attributes' in row?row.attributes:'',
    unit:row && 'unit' in row?row.unit:'件',description:row && 'description' in row?row.description:'',
    categoryId:row && 'categoryId' in row?row.categoryId:categories.value.find(c=>c.status)?.id}
  editor.value=type
}
async function commit(operation:()=>Promise<unknown>,message:string) {
  if(saving.value) return
  saving.value=true
  try {
    await operation()
    editor.value=''
    ElMessage.success(message)
    await load()
    if(selected.value && showSkus.value) await listSkus(selected.value)
    emit('changed')
  } catch { /* Request interceptor shows the server message. Keep edits available for retry. */ }
  finally { saving.value=false }
}
async function save() {
  const f=fields.value
  const batch=editor.value.startsWith('批量')
  if (!batch && (!f.name || !f.code)) return ElMessage.warning('请填写名称和编码')
  if (editor.value==='分类') {
    return commit(()=>write(`admin/categories${f.id?`/${f.id}`:''}`,{code:f.code,name:f.name,status:f.status}),'分类已保存')
  }
  if (editor.value==='商品') {
    if (!f.unit||!f.categoryId) return ElMessage.warning('请选择分类并填写单位')
    const data={name:f.name,categoryId:f.categoryId,status:f.status,description:f.description,unit:f.unit}
    return commit(()=> f.id ? write(`admin/products/${f.id}`,data,'put') :
      write('product',{...data,productCode:f.code,productName:f.name,salePrice:f.price}),'商品已保存')
  }
  if (editor.value==='规格') {
    const data={productId:selected.value!.id,skuName:f.name,skuCode:f.code,skuAttributes:f.attributes}
    return commit(()=> f.id ? write(`product-sku/${f.id}`,data,'put') :
      write('product-sku',{...data,salePrice:f.price,stock:f.stock}),'规格已保存')
  }
  const ids=selectedIds.value
  if (!ids.length || ids.length>100) return ElMessage.warning('请选择 1 至 100 条规格')
  const price=editor.value==='批量调价'
  if (price && !(f.price>=0) || !price && (!Number.isInteger(f.stock) || f.stock < (f.operation==='set'?0:1))) {
    return ElMessage.warning('请核对价格或调整数量')
  }
  const label = price ? `售价统一改为 ${yuan(f.price)}` : `${f.operation==='set'?'库存改为':f.operation==='in'?'增加':'减少'} ${f.stock} 件`
  if(!await ElMessageBox.confirm(`所选 ${ids.length} 个 SKU 将分别${label}。`,'确认批量变更',
    {confirmButtonText:'确认变更',cancelButtonText:'取消'}).catch(()=>false)) return
  const rows=ids.map(skuId=>price?{skuId,salePrice:f.price}:{skuId,stockQuantity:f.stock,operationType:f.operation})
  return commit(()=>write(`product-sku/batch/${price?'price':'stock'}`,rows,'put'),'规格已批量更新')
}
async function toggle(row:Sku|Product,isSku=false) {
  const next=1-row.status
  const label=isSku?(next?'启用':'停用'):(next?'上架':'下架')
  if(!await ElMessageBox.confirm(`确认${label}「${row.name}」？`,`${label}${isSku?'规格':'商品'}`).catch(()=>false)) return
  return commit(()=>isSku ? write(`product-sku/${row.id}/status`,null,'put',{status:next}) :
    write(`admin/products/${row.id}`,{...row,status:next},'put'),`已${label}`)
}
function reset() {
  keyword.value=''
  categoryId.value=undefined
  status.value=undefined
  load(true)
}
onMounted(()=>load())
defineExpose({load})
</script>
<template>
  <section data-testid="mall-catalog">
    <form class="toolbar" @submit.prevent="load(true)">
      <el-input v-model.trim="keyword" clearable placeholder="商品名称或编码" maxlength="200" style="max-width:240px"/>
      <el-select v-model="categoryId" clearable placeholder="全部分类" aria-label="商品分类" style="max-width:180px">
        <el-option v-for="c in categories" :key="c.id" :value="c.id" :label="c.name"/>
      </el-select>
      <el-select v-model="status" clearable placeholder="上架状态" aria-label="上架状态" style="max-width:135px">
        <el-option :value="1" label="已上架"/><el-option :value="0" label="已下架"/>
      </el-select>
      <el-button native-type="submit">查询</el-button><el-button text @click="reset">重置</el-button>
      <el-button @click="showCategories=true">商品分类</el-button>
      <el-button v-if="editable" type="primary" :disabled="busy || error" @click="open('商品')">新增商品</el-button>
    </form>
    <el-result v-if="error" title="未能加载商品"><template #extra><el-button @click="load()">重试</el-button></template></el-result>
    <template v-else>
      <table v-loading="busy" class="mall-list" data-testid="mall-products">
        <thead><tr><th>商品 / 编码</th><th>分类</th><th>默认售价</th><th>库存</th><th>上架状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="p in products" :key="p.id">
            <td><b>{{ p.name }}</b><small>{{ p.code }}</small></td><td data-label="分类">{{ p.categoryName }}</td>
            <td data-label="默认售价">{{ yuan(p.price) }}</td><td data-label="库存">{{ p.stock }} {{ p.unit }}</td>
            <td data-label="状态"><span class="status-chip">{{ !p.categoryStatus?'分类停用':p.status===1?'已上架':'已下架' }}</span></td>
            <td><el-button link type="primary" @click="listSkus(p)">规格 ({{ p.skuCount }})</el-button>
              <template v-if="editable"><el-button link @click="open('商品',p)">编辑</el-button>
                <el-button link @click="toggle(p)">{{ p.status===1?'下架':'上架' }}</el-button>
              </template>
            </td>
          </tr>
        </tbody>
      </table>
      <el-empty v-if="!busy && !total" description="未找到匹配的商品" :image-size="70"/>
      <el-pagination v-model:current-page="current" :total="total" :page-size="12" :pager-count="5" layout="prev, pager, next" @current-change="load()"/>
    </template>
    <el-drawer v-model="showCategories" title="商品分类" size="min(520px,100%)">
      <el-button v-if="editable" type="primary" @click="open('分类')">新增分类</el-button>
      <section v-for="c in categories" :key="c.id" class="catalog-row">
        <div><b>{{ c.name }}</b><small>{{ c.code }} · {{ c.productCount }} 款 · {{ c.status?'启用':'停用' }}</small></div>
        <el-button v-if="editable" link type="primary" @click="open('分类',c)">编辑分类</el-button>
      </section>
    </el-drawer>
    <el-drawer v-model="showSkus" :title="`商品规格 · ${selected?.name}`" size="min(730px,100%)">
      <div v-if="editable" class="toolbar">
        <el-button type="primary" @click="open('规格')">新增规格</el-button>
        <el-button :disabled="!selectedIds.length" @click="open('批量调价')">批量调价</el-button>
        <el-button :disabled="!selectedIds.length" @click="open('批量调整库存')">批量调整库存</el-button>
      </div>
      <el-skeleton v-if="loadingSkus" animated :rows="5"/>
      <el-result v-else-if="skuError" title="规格加载失败"><template #extra><el-button @click="selected && listSkus(selected)">重试</el-button></template></el-result>
      <el-empty v-else-if="!skus.length" description="尚未添加规格"/>
      <template v-else>
        <p class="muted">库存合计 {{ selected?.stock }} {{ selected?.unit }} · 仅统计启用规格</p>
        <section v-for="s in skus" :key="s.id" class="catalog-row" data-testid="mall-sku">
          <input v-if="editable" v-model="selectedIds" type="checkbox" :value="s.id" :aria-label="`选择 ${s.name}`"/>
          <div><b>{{ s.name }}</b> <span v-if="s.isDefault" class="status-chip">默认</span>
            <span v-if="!s.status" class="status-chip">已停用</span>
            <small>{{ s.code }} · {{ s.attributes || '无附加属性' }}</small>
          </div>
          <div>{{ yuan(s.price) }}<small>库存 {{ s.stock }}</small></div>
          <span v-if="editable">
            <el-button link @click="open('规格',s)">编辑</el-button>
            <el-button link :disabled="saving" @click="toggle(s,true)">{{ s.status?'停用':'启用' }}</el-button>
            <el-button v-if="s.status && !s.isDefault" link type="primary" :disabled="saving"
              @click="commit(()=>write(`product-sku/${s.id}/default`,null,'put'),'已更新默认规格')">设为默认</el-button>
          </span>
        </section>
      </template>
    </el-drawer>
    <el-dialog :model-value="!!editor" :title="heading" width="min(500px,95vw)" append-to-body :close-on-click-modal="false"
      @update:model-value="editor=''">
      <el-form label-position="top" @submit.prevent="save">
        <template v-if="!editor.startsWith('批量')">
          <el-form-item label="编码" required><el-input v-model.trim="fields.code" :disabled="!!fields.id" placeholder="填写编码" maxlength="64"/></el-form-item>
          <el-form-item label="名称" required><el-input v-model.trim="fields.name" placeholder="填写名称" :maxlength="editor==='分类'?100:200"/></el-form-item>
        </template>
        <el-form-item v-if="editor==='分类'" label="分类状态">
          <el-switch v-model="fields.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用"/>
          <small>停用后，买家无法查看或购买该分类的商品。</small>
        </el-form-item>
        <template v-if="editor==='商品'">
          <el-form-item label="商品分类" required><el-select v-model="fields.categoryId">
            <el-option v-for="c in categories" :key="c.id" :value="c.id" :label="c.name" :disabled="!c.status"/>
          </el-select></el-form-item>
          <el-form-item label="单位" required><el-input v-model.trim="fields.unit" maxlength="32"/></el-form-item>
          <el-form-item label="描述"><el-input v-model="fields.description" type="textarea" maxlength="2000"/></el-form-item>
        </template>
        <el-form-item v-if="editor==='规格'" label="规格属性"><el-input v-model.trim="fields.attributes" placeholder="例如：深蓝 / A5 / 80 页" maxlength="500"/></el-form-item>
        <el-form-item v-if="editor==='批量调价'||(!fields.id && ['规格','商品'].includes(editor))" label="销售单价（元）" required>
          <el-input-number v-model="fields.price" :min="0" :precision="2" :max="999999999.99"/>
        </el-form-item>
        <el-form-item v-if="editor==='批量调整库存'" label="调整方式">
          <el-radio-group v-model="fields.operation"><el-radio-button value="in">增加</el-radio-button>
            <el-radio-button value="out">减少</el-radio-button><el-radio-button value="set">设为</el-radio-button></el-radio-group>
        </el-form-item>
        <el-form-item v-if="editor==='批量调整库存'||(editor==='规格'&&!fields.id)" label="库存数量" required>
          <el-input-number v-model="fields.stock" :min="0" :max="2147483647" :precision="0"/>
        </el-form-item>
        <small v-if="editor.startsWith('批量')">将更新所选的 {{ selectedIds.length }} 个商城 SKU，ERP 库存独立记账。</small>
      </el-form>
      <template #footer><el-button @click="editor=''">取消</el-button><el-button type="primary" :loading="saving" @click="save">保存</el-button></template>
    </el-dialog>
  </section>
</template>
<style scoped>
.catalog-row { display:flex;align-items:center;gap:16px;flex-wrap:wrap;border-bottom:1px solid #e3e8ef;padding:16px 0 }
.catalog-row>div:first-of-type { flex:1 1 160px;overflow-wrap:anywhere }
input[type=checkbox] { width:18px;height:18px;accent-color:#2f50cf }
small { display:block;color:#66758b;margin-top:5px }
</style>
